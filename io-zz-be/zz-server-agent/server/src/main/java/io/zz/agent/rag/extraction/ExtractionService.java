package io.zz.agent.rag.extraction;

import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.agent.rag.extraction.splitter.model.ChunkConfig;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;

import java.io.InputStream;
import java.util.List;

/**
 * 文档解析与分片对外服务，屏蔽解析器 / 分片器的选择细节。
 * <p>
 * 对外两类能力：
 * <ol>
 *   <li>已有纯文本：{@link #split(String, ChunkStrategy, ChunkConfig)} 直接按策略分片；</li>
 *   <li>文件：{@link #parse(InputStream, String, ParserType, ParseConfig)} 解析，
 *       {@link #extract(InputStream, String, ParserType, ParseConfig, ChunkStrategy, ChunkConfig)} 解析 + 分片一步完成，
 *       或 {@link #extractByUrl(String, ParserType, ParseConfig, ChunkStrategy, ChunkConfig)} 通过 OSS 地址下载后处理。</li>
 * </ol>
 * 解析器类型 / 分片策略与对应参数均由调用方显式传入且须完整合法；
 * 缺失或非法时直接抛 {@code INVALID_PARAMS}，解析失败。
 */
public interface ExtractionService {

    /**
     * 按指定分片策略与参数对纯文本分片。
     */
    List<TextChunk> split(String text, ChunkStrategy strategy, ChunkConfig config);

    /**
     * 按指定解析器与参数解析文件流。调用方负责关闭输入流。
     */
    ParseResult parse(InputStream input, String filename, ParserType type, ParseConfig config);

    /**
     * 文件流「解析 + 分片」一步完成。输入流由本方法负责关闭。
     */
    ExtractionResult extract(InputStream input, String filename,
                             ParserType parserType, ParseConfig parseConfig,
                             ChunkStrategy chunkStrategy, ChunkConfig chunkConfig);

    /**
     * 通过 OSS 地址下载文件后执行「解析 + 分片」。
     */
    ExtractionResult extractByUrl(String fileUrl,
                                  ParserType parserType, ParseConfig parseConfig,
                                  ChunkStrategy chunkStrategy, ChunkConfig chunkConfig);
}
