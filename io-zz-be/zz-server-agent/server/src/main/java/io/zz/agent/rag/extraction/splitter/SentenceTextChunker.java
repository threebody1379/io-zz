package io.zz.agent.rag.extraction.splitter;

import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 整句聚合分片：先按中英文句末标点把文本切成完整句子，再把句子贪心聚合到目标长度，
 * 片间保留尾部句子作为重叠上下文。任何分片边界都不会落在句子中间。
 * <p>
 * 句末边界：
 * <ul>
 *   <li>中文：{@code 。 ！ ？ …}；</li>
 *   <li>英文：{@code . ! ?}（且其后为空白 / 文末，规避 3.14 这类小数点误切）；</li>
 *   <li>换行：段落结束本身也是语义边界。</li>
 * </ul>
 * 适合 FAQ、客服问答、短句政策类文本；句子长短差异大时块大小不均衡是其固有短板。
 * 单句本身超长时退化为字符滑窗硬切，保证不产出超过目标长度的单片。
 */
@Component
public class SentenceTextChunker implements TextChunker {

    /**
     * 切句正则（后瞻 / 前瞻断言，仅切位置不吞字符）：
     * 中文句末标点之后 ｜ 英文句末标点且后接空白 ｜ 换行符之后。
     */
    private static final String SENTENCE_BOUNDARY = "(?<=[。！？…])|(?<=[.!?])(?=\\s)|(?<=\n)";

    @Override
    public ChunkStrategy strategy() {
        return ChunkStrategy.SENTENCE;
    }

    @Override
    public List<TextChunk> chunk(ParseResult document, SplitOptions options) {
        int chunkSize = options.getChunkSize();
        int overlap = options.getOverlap();

        String[] segments = document.getText().split(SENTENCE_BOUNDARY);
        List<String> sentences = new ArrayList<>();
        for (String segment : segments) {
            String sentence = segment.strip();
            if (!sentence.isEmpty()) {
                sentences.add(sentence);
            }
        }

        List<TextChunk> chunks = new ArrayList<>();
        List<String> current = new ArrayList<>();
        int currentLen = 0;
        for (String sentence : sentences) {
            if (sentence.length() > chunkSize) {
                // 单句超长：先结算已有句子，再对该句做字符滑窗硬切
                if (!current.isEmpty()) {
                    chunks.add(TextChunk.builder().text(String.join("", current)).build());
                    current.clear();
                    currentLen = 0;
                }
                ChunkSupport.hardWrap(sentence, chunkSize, overlap)
                        .forEach(text -> chunks.add(TextChunk.builder().text(text).build()));
                continue;
            }
            if (!current.isEmpty() && currentLen + sentence.length() > chunkSize) {
                chunks.add(TextChunk.builder().text(String.join("", current)).build());
                // 保留尾部总长 ≤ overlap 的句子作为下一片的上下文
                while (!current.isEmpty() && currentLen - current.get(0).length() > overlap) {
                    currentLen -= current.remove(0).length();
                }
            }
            current.add(sentence);
            currentLen += sentence.length();
        }
        if (!current.isEmpty()) {
            chunks.add(TextChunk.builder().text(String.join("", current)).build());
        }
        return chunks;
    }
}
