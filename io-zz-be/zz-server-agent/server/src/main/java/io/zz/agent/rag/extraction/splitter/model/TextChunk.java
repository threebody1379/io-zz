package io.zz.agent.rag.extraction.splitter.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 文本分片：分片正文 + 溯源 / 增强元数据。
 * <p>
 * {@link #index} 由 {@code ExtractionService} 在分片完成后统一编排（分片器内部无需维护）。
 * {@link #metadata} 常见键：{@code page}（起始页码）、{@code heading}（标题层级路径）、
 * {@code blockType}（结构化分片时的主导块类型）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TextChunk {

    /** 分片序号（从 0 开始，按文档顺序） */
    private int index;

    /** 分片正文 */
    private String text;

    /** 溯源元数据，不为 null（无附加信息时为空 Map） */
    @Builder.Default
    private Map<String, Object> metadata = Map.of();
}
