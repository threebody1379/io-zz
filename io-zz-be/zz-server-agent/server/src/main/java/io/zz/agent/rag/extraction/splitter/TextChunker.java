package io.zz.agent.rag.extraction.splitter;

import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;

import java.util.List;

/**
 * 文本分片器 SPI。实现类注册为 Spring Bean 后，由 {@code ExtractionService}
 * 按 {@link #strategy()} 选择。
 */
public interface TextChunker {

    /**
     * 该实现对应的分片策略。
     */
    ChunkStrategy strategy();

    /**
     * 对解析产物执行分片。
     *
     * @param document 解析产物（纯文本 + 结构化块）
     * @param options  已填充默认值的分片选项（chunkSize / overlap 不为 null）
     * @return 分片列表（index 由服务层统一编排，实现内可留默认值）
     */
    List<TextChunk> chunk(ParseResult document, SplitOptions options);
}
