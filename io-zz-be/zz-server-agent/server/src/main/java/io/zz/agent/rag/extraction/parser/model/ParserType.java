package io.zz.agent.rag.extraction.parser.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文档解析器类型。
 */
@Getter
@AllArgsConstructor
public enum ParserType {

    /**
     * Apache Tika：本地解析，自动识别 PDF/DOCX/XLSX/PPTX/TXT/MD/HTML 等常见格式，无外部依赖。
     */
    TIKA("Apache Tika 本地解析"),

    /**
     * Docling（docling-serve）：远端版面理解服务，PDF 表格 / 阅读序 / 标题层级识别更强，
     * 远端地址 / apiKey 由文档的 {@code ParseConfig} 传入。
     */
    DOCLING("Docling 远端版面解析");

    private final String desc;
}
