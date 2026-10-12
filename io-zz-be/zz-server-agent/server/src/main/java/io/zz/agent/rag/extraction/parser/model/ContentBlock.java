package io.zz.agent.rag.extraction.parser.model;

import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 结构化内容块：解析器保留的文档结构单元（标题 / 段落 / 表格等），
 * 供 {@link ChunkStrategy#STRUCTURED} 结构化分片使用。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentBlock {

    /** 块类型 */
    private BlockType type;

    /** 块文本（已去除首尾空白） */
    private String text;

    /** 标题层级（1-6），仅 {@link BlockType#HEADING} 使用 */
    private int level;

    /** 所在页码（从 1 开始，无法识别时为 0） */
    private int page;
}
