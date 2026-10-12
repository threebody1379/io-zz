package io.zz.agent.rag.extraction.parser;

import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.parser.model.ParserType;

import java.io.InputStream;

/**
 * 文档解析器 SPI：输入文件字节流，输出纯文本与结构化内容块。
 * <p>
 * 实现约定：不关闭传入的 {@link InputStream}（由调用方统一管理生命周期）。
 */
public interface DocumentParser {

    /**
     * 解析器类型，唯一标识，{@code ExtractionService} 据此选择实现。
     */
    ParserType type();

    /**
     * 解析文档。
     *
     * @param input    文件字节流（不为 null）
     * @param filename 文件名（用于类型探测，可为 null）
     * @param config   解析配置（解析器类型对应的参数，如 Docling 的 baseUrl / apiKey / OCR 等）
     * @return 解析产物（正文与结构化块）
     */
    ParseResult parse(InputStream input, String filename, ParseConfig config);
}

