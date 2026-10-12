package io.zz.agent.rag.extraction;

import io.zz.agent.rag.extraction.parser.DocumentParser;
import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.agent.rag.extraction.splitter.model.ChunkConfig;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import io.zz.agent.rag.extraction.splitter.TextChunker;
import io.zz.infra.oss.api.OssApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * {@link ExtractionService} 实现：解析器 / 分片器以 SPI + Spring Bean List 注入，按枚举路由。
 * <p>
 * 解析器类型 / 分片策略与对应参数<b>必须</b>由调用方显式传入且完整合法，
 * 不提供任何全局默认兜底；缺失或非法时直接抛 {@code INVALID_PARAMS}，解析失败。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractionServiceImpl implements ExtractionService {

    private final OssApi ossApi;
    private final List<DocumentParser> parsers;
    private final List<TextChunker> chunkers;

    private final Map<ParserType, DocumentParser> parserMap = new EnumMap<>(ParserType.class);
    private final Map<ChunkStrategy, TextChunker> chunkerMap = new EnumMap<>(ChunkStrategy.class);

    @PostConstruct
    public void init() {
        parsers.forEach(parser -> parserMap.put(parser.type(), parser));
        chunkers.forEach(chunker -> chunkerMap.put(chunker.strategy(), chunker));
        log.info("ExtractionService 初始化完成: parsers={}, chunkers={}", parserMap.keySet(), chunkerMap.keySet());
    }

    @Override
    public List<TextChunk> split(String text, ChunkStrategy strategy, ChunkConfig config) {
        SplitOptions resolved = validateChunkConfig(strategy, config);
        ParseResult document = ParseResult.builder()
                .parserType(ParserType.TIKA)
                .text(text == null ? "" : text)
                .build();
        return doChunk(document, resolved);
    }

    @Override
    public ParseResult parse(InputStream input, String filename, ParserType type, ParseConfig config) {
        ParseConfig validated = validateParseConfig(type, config);
        return selectParser(type).parse(input, filename, validated);
    }

    @Override
    public ExtractionResult extract(InputStream input, String filename,
                                    ParserType parserType, ParseConfig parseConfig,
                                    ChunkStrategy chunkStrategy, ChunkConfig chunkConfig) {
        ParseConfig validatedParse = validateParseConfig(parserType, parseConfig);
        SplitOptions validatedSplit = validateChunkConfig(chunkStrategy, chunkConfig);
        try (InputStream in = input) {
            ParseResult document = selectParser(parserType).parse(in, filename, validatedParse);
            List<TextChunk> chunks = doChunk(document, validatedSplit);
            return ExtractionResult.builder()
                    .document(document)
                    .options(validatedSplit)
                    .chunks(chunks)
                    .build();
        } catch (Exception e) {
            if (e instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw ResultCode.RUNTIME_EXCEPTION.toException("文档解析分片失败: " + filename, e);
        }
    }

    @Override
    public ExtractionResult extractByUrl(String fileUrl,
                                         ParserType parserType, ParseConfig parseConfig,
                                         ChunkStrategy chunkStrategy, ChunkConfig chunkConfig) {
        Zssert.checkStringNotEmpty(fileUrl, ResultCode.INVALID_PARAMS, "文件地址不能为空");
        byte[] bytes = ossApi.download(fileUrl);
        String filename = filenameOf(fileUrl);
        return extract(new ByteArrayInputStream(bytes), filename, parserType, parseConfig, chunkStrategy, chunkConfig);
    }

    // ============================ 校验（无全局兜底，缺失即失败） ============================

    private ParseConfig validateParseConfig(ParserType type, ParseConfig config) {
        Zssert.checkNonNull(type, ResultCode.INVALID_PARAMS, "解析器类型不能为空");
        if (type == ParserType.TIKA) {
            // Tika 本地解析无外部参数，允许配置为空
            return config == null ? ParseConfig.builder().build() : config;
        }
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "解析配置不能为空");
        if (type == ParserType.DOCLING) {
            Zssert.checkStringNotEmpty(config.getDoclingBaseUrl(), ResultCode.INVALID_PARAMS,
                    "Docling 解析要求配置 baseUrl（parseConfig.doclingBaseUrl）");
        }
        return config;
    }

    private SplitOptions validateChunkConfig(ChunkStrategy strategy, ChunkConfig config) {
        Zssert.checkNonNull(strategy, ResultCode.INVALID_PARAMS, "分片策略不能为空");
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "分片配置不能为空");
        Integer chunkSize = config.getChunkSize();
        Integer overlap = config.getOverlap();
        Zssert.checkNonNull(chunkSize, ResultCode.INVALID_PARAMS, "分片大小不能为空");
        Zssert.checkNonNull(overlap, ResultCode.INVALID_PARAMS, "分片重叠不能为空");
        Zssert.check(chunkSize > 0, ResultCode.INVALID_PARAMS, "分片大小必须大于 0: %s", chunkSize);
        Zssert.check(overlap >= 0 && overlap < chunkSize, ResultCode.INVALID_PARAMS,
                "分片重叠必须满足 0 <= overlap < chunkSize: chunkSize=%s overlap=%s", chunkSize, overlap);

        return SplitOptions.builder()
                .strategy(strategy)
                .chunkSize(chunkSize)
                .overlap(overlap)
                .build();
    }

    // ============================ 内部工具 ============================

    private List<TextChunk> doChunk(ParseResult document, SplitOptions options) {
        TextChunker chunker = chunkerMap.get(options.getStrategy());
        Zssert.checkNonNull(chunker, ResultCode.INVALID_PARAMS, "不支持的分片策略: %s", options.getStrategy());
        List<TextChunk> chunks = chunker.chunk(document, options);
        for (int i = 0; i < chunks.size(); i++) {
            chunks.get(i).setIndex(i);
        }
        return chunks;
    }

    private DocumentParser selectParser(ParserType type) {
        DocumentParser parser = parserMap.get(type);
        if (parser == null) {
            if (type == ParserType.DOCLING) {
                throw ResultCode.INVALID_PARAMS.toException(
                        "Docling 解析器未装配（缺少 docling-serve-client 依赖），请将解析器切换为 tika");
            }
            throw ResultCode.INVALID_PARAMS.toException("未找到可用的文档解析器: %s", type);
        }
        return parser;
    }

    /** 从 URL 路径中提取文件名（去掉 query），失败时返回 null */
    private static String filenameOf(String fileUrl) {
        try {
            String path = URI.create(fileUrl).getPath();
            if (path == null) {
                return null;
            }
            int slash = path.lastIndexOf('/');
            String name = slash >= 0 ? path.substring(slash + 1) : path;
            return name.isBlank() ? null : name;
        } catch (Exception e) {
            return null;
        }
    }
}
