package io.zz.agent.rag.extraction;

import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 解析 + 分片的完整产物。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExtractionResult {

    /** 解析产物（正文 / 结构化块 / 元数据） */
    private ParseResult document;

    /** 实际使用的分片选项（已填充默认值） */
    private SplitOptions options;

    /** 分片结果（index 已按顺序编排） */
    private List<TextChunk> chunks;
}
