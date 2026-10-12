package io.zz.agent.rag.extraction.parser;

import ai.docling.serve.api.DoclingServeApi;
import ai.docling.serve.api.convert.request.ConvertDocumentRequest;
import ai.docling.serve.api.convert.request.options.ConvertDocumentOptions;
import ai.docling.serve.api.convert.request.options.OutputFormat;
import ai.docling.serve.api.convert.request.source.FileSource;
import ai.docling.serve.api.convert.response.ConvertDocumentResponse;
import ai.docling.serve.api.convert.response.DocumentResponse;
import ai.docling.serve.api.convert.response.InBodyConvertDocumentResponse;
import io.zz.agent.rag.extraction.parser.model.ContentBlock;
import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLConnection;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 基于 Docling（docling-serve）的文档解析器。
 * <p>
 * Docling 具备版面理解能力（阅读顺序、表格结构、标题层级、OCR 等），解析质量尤其是
 * 复杂 PDF 优于 Tika；它以独立服务形式部署，本类通过官方 {@code docling-serve-client}
 * 以 base64 文件上传调用。
 * <p>
 * 与 Tika 不同，Docling 的远端地址 / apiKey / OCR 等参数<b>随文档的 {@link ParseConfig}
 * 传入</b>，不再依赖全局 {@code ExtractionProperties}。本类始终注册为 Bean，
 * 当某篇文档的 {@code parserType = DOCLING} 时按其配置构建客户端并解析；
 * 客户端按 {@code baseUrl + apiKey} 缓存复用，避免每次重建 HttpClient。
 * <p>
 * 返回正文优先采用 Markdown（保留 {@code #} 标题与 {@code |} 表格文本），并从 Markdown
 * 还原结构化块供结构化分片使用。
 */
@Slf4j
@Component
public class DoclingDocumentParser implements DocumentParser {

    /** 客户端缓存键：baseUrl + apiKey */
    private final ConcurrentMap<String, DoclingServeApi> clientCache = new ConcurrentHashMap<>();

    @Override
    public ParserType type() {
        return ParserType.DOCLING;
    }

    @Override
    public ParseResult parse(InputStream input, String filename, ParseConfig config) {
        Zssert.checkNonNull(input, ResultCode.INVALID_PARAMS, "文档输入流不能为空");
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "Docling 解析配置不能为空");
        Zssert.checkStringNotEmpty(config.getDoclingBaseUrl(), ResultCode.INVALID_PARAMS,
                "Docling 解析要求配置 baseUrl（parseConfig.doclingBaseUrl）");

        String name = StringUtils.hasText(filename) ? filename : "document";

        byte[] bytes = readAll(input, name);
        boolean ocr = config.getOcr() != null && config.getOcr();
        ConvertDocumentRequest request = ConvertDocumentRequest.builder()
                .source(FileSource.builder()
                        .filename(name)
                        .base64String(Base64.getEncoder().encodeToString(bytes))
                        .build())
                .options(ConvertDocumentOptions.builder()
                        .toFormat(OutputFormat.MARKDOWN)
                        .doOcr(ocr)
                        .build())
                .build();

        ConvertDocumentResponse response;
        try {
            response = getOrCreateApi(config).convertSource(request);
        } catch (Exception e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("Docling 文档解析失败: " + name, e);
        }

        if (!(response instanceof InBodyConvertDocumentResponse inBody) || inBody.getDocument() == null) {
            throw ResultCode.RUNTIME_EXCEPTION.toException(
                    "Docling 返回了非预期的响应类型（期望 in-body 文档内容）: %s, status=%s",
                    response.getClass().getSimpleName(), response.getResponseType());
        }
        DocumentResponse document = inBody.getDocument();
        if (!"success".equalsIgnoreCase(inBody.getStatus())) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("Docling 文档解析未成功: %s, errors=%s",
                    name, inBody.getErrors());
        }

        String markdown = document.getMarkdownContent();
        String text = StringUtils.hasText(markdown) ? markdown : document.getTextContent();
        if (text == null) {
            text = "";
        }
        List<ContentBlock> blocks = MarkdownBlockParser.parse(text);
        return ParseResult.builder()
                .filename(name)
                .contentType(URLConnection.guessContentTypeFromName(name))
                .parserType(ParserType.DOCLING)
                .text(text.strip())
                .blocks(blocks)
                .build();
    }

    private DoclingServeApi getOrCreateApi(ParseConfig config) {
        String key = config.getDoclingBaseUrl() + "::" + (config.getDoclingApiKey() == null ? "" : config.getDoclingApiKey());
        return clientCache.computeIfAbsent(key, k -> {
            var builder = DoclingServeApi.builder()
                    .baseUrl(config.getDoclingBaseUrl())
                    .connectTimeout(Duration.ofSeconds(
                            config.getConnectTimeoutSeconds() != null ? config.getConnectTimeoutSeconds() : 10))
                    .readTimeout(Duration.ofSeconds(
                            config.getReadTimeoutSeconds() != null ? config.getReadTimeoutSeconds() : 300));
            if (StringUtils.hasText(config.getDoclingApiKey())) {
                builder.apiKey(config.getDoclingApiKey());
            }
            DoclingServeApi api = builder.build();
            log.info("Docling 客户端已创建 baseUrl={}", config.getDoclingBaseUrl());
            return api;
        });
    }

    private static byte[] readAll(InputStream input, String filename) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            input.transferTo(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("读取文档字节失败: " + filename, e);
        }
    }
}
