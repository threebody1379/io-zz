package io.zz.agent.rag.extraction.parser.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文档结构化块类型：解析器从文档标签（Tika XHTML / Docling Markdown）中识别出的内容单元类别。
 */
@Getter
@AllArgsConstructor
public enum BlockType {

    /** 标题，{@link ContentBlock#getLevel()} 为标题层级（1-6） */
    HEADING("标题"),

    /** 普通段落 */
    PARAGRAPH("段落"),

    /** 列表项 */
    LIST_ITEM("列表项"),

    /** 表格（含行列换行的完整表格文本） */
    TABLE("表格"),

    /** 页（仅承载页码边界，正文为该页内容） */
    PAGE("页");

    private final String desc;
}
