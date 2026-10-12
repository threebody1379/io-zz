package io.zz.agent.rag.extraction.parser.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 文档解析产物：纯文本正文 + 结构化块 + 基础元数据。
 * <p>
 * {@link #blocks} 与 {@link #text} 描述同一份内容的两种视图：
 * {@code text} 供纯文本分片策略使用，{@code blocks} 供结构化分片使用，
 * 标题换行在两种视图中都予以保留（结构化分片的前提）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParseResult {

    /** 文件名（用于类型探测与溯源，可为 null） */
    private String filename;

    /** 解析器探测到的 MIME 类型，可为 null */
    private String contentType;

    /** 实际使用的解析器 */
    private ParserType parserType;

    /** 纯文本正文（保留标题与段落换行） */
    private String text;

    /** 结构化内容块（按文档阅读顺序），不支持结构提取时为空列表 */
    @Builder.Default
    private List<ContentBlock> blocks = List.of();
}
