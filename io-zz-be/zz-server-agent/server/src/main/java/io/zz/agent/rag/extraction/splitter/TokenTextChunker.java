package io.zz.agent.rag.extraction.splitter;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingRegistry;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.IntArrayList;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 固定 Token 滑动窗口分片：核心切窗由 spring-ai 内置 {@link TokenTextSplitter} 完成
 * （jtokkit CL100K_BASE BPE 编码，与 GPT-4 / text-embedding-3 同款 Token 口径）。
 * <p>
 * 内置实现不支持片间重叠，这里按 {@code chunkSize - overlap} 切窗后，
 * 为每片前置上一片末尾 {@code overlap} 个 Token 作为重叠上下文，保证总片长不超过 {@code chunkSize}。
 * <p>
 * 与嵌入模型的 Token 计量口径一致，片长可控；但不感知段落 / 章节结构，可能切断语义。
 * 适合无结构爬虫文本、日志与快速原型。
 */
@Component
public class TokenTextChunker implements TextChunker {

    /** 与内置 splitter 同款的 CL100K_BASE 编码，用于切取重叠前缀 */
    private static final Encoding ENCODING;

    static {
        EncodingRegistry registry = Encodings.newLazyEncodingRegistry();
        ENCODING = registry.getEncoding(EncodingType.CL100K_BASE);
    }

    @Override
    public ChunkStrategy strategy() {
        return ChunkStrategy.TOKEN;
    }

    @Override
    public List<TextChunk> chunk(ParseResult document, SplitOptions options) {
        int chunkSize = options.getChunkSize();
        int overlap = options.getOverlap();

        // 内置 splitter 无重叠参数：窗口缩小到 chunkSize - overlap，给重叠前缀留出额度；
        // minChunkLengthToEmbed=0 不丢弃过短小片，保证内容无损
        TokenTextSplitter splitter = TokenTextSplitter.builder()
                .withChunkSize(chunkSize - overlap)
                .withMinChunkLengthToEmbed(0)
                .withMaxNumChunks(Integer.MAX_VALUE)
                .build();
        List<String> baseChunks = splitter.split(new Document(document.getText()))
                .stream().map(Document::getText).toList();

        List<TextChunk> chunks = new ArrayList<>(baseChunks.size());
        String prevTail = "";
        for (String base : baseChunks) {
            String text = prevTail + base;
            if (!text.isBlank()) {
                chunks.add(TextChunk.builder().text(text).build());
            }
            prevTail = tailTokens(base, overlap);
        }
        return chunks;
    }

    /** 取文本末尾 {@code overlap} 个 Token 解码出的文本，作为下一片的重叠前缀 */
    private static String tailTokens(String text, int overlap) {
        if (overlap <= 0 || text.isEmpty()) {
            return "";
        }
        List<Integer> tokens = ENCODING.encode(text).boxed();
        int from = Math.max(0, tokens.size() - overlap);
        IntArrayList tail = new IntArrayList(tokens.size() - from);
        for (int i = from; i < tokens.size(); i++) {
            tail.add(tokens.get(i));
        }
        return ENCODING.decode(tail);
    }
}
