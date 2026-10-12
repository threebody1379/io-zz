package io.zz.agent.rag.extraction.splitter;

import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 递归字符分片（LangChain RecursiveCharacterTextSplitter 同款思路）：
 * 按分隔符优先级 {@code 段落 → 换行 → 中文句读 → 英文句读 → 空格 → 单字符} 尝试切分，
 * 尽量在最高层（语义最完整）的分隔符处成块；切出的小块再贪心聚合到目标长度，
 * 片间保留尾部小块作为重叠。
 * <p>
 * 对中英混排企业文档（PDF / Word / Markdown）通用性最好，是默认分片策略；
 * 前提是解析阶段保留换行与标题（本项目的解析器均保留）。
 */
@Component
public class RecursiveCharacterTextChunker implements TextChunker {

    /**
     * 分隔符优先级：从「段落边界」逐级退化到「单字符硬切」。
     * 中文句读（。！？；）排在英文标点之前，更贴合中文文档。
     */
    private static final List<String> SEPARATORS = List.of(
            "\n\n", "\n",
            "。", "！", "？", "；",
            ".", "!", "?", ";",
            " ", "");

    @Override
    public ChunkStrategy strategy() {
        return ChunkStrategy.RECURSIVE_CHARACTER;
    }

    @Override
    public List<TextChunk> chunk(ParseResult document, SplitOptions options) {
        int chunkSize = options.getChunkSize();
        int overlap = options.getOverlap();
        List<String> chunks = splitText(document.getText(), chunkSize, overlap, SEPARATORS);
        List<TextChunk> result = new ArrayList<>(chunks.size());
        for (String chunk : chunks) {
            String text = chunk.strip();
            if (!text.isEmpty()) {
                result.add(TextChunk.builder().text(text).build());
            }
        }
        return result;
    }

    private List<String> splitText(String text, int chunkSize, int overlap, List<String> separators) {
        // 找到文本中出现的最高优先级分隔符；一个都没命中时用最后一级（单字符）
        String separator = separators.get(separators.size() - 1);
        List<String> nextSeparators = List.of();
        for (int i = 0; i < separators.size(); i++) {
            String candidate = separators.get(i);
            if (candidate.isEmpty() || text.contains(candidate)) {
                separator = candidate;
                nextSeparators = i + 1 < separators.size() ? separators.subList(i + 1, separators.size()) : List.of();
                break;
            }
        }

        List<String> pieces = splitKeepSeparator(text, separator);

        List<String> chunks = new ArrayList<>();
        List<String> goodPieces = new ArrayList<>();
        for (String piece : pieces) {
            if (piece.isEmpty()) {
                continue;
            }
            if (piece.length() < chunkSize) {
                goodPieces.add(piece);
            } else {
                // 超长小块：先结算已累积的小块，再用更细一级分隔符递归切割
                if (!goodPieces.isEmpty()) {
                    chunks.addAll(ChunkSupport.mergeWithOverlap(goodPieces, chunkSize, overlap));
                    goodPieces.clear();
                }
                if (nextSeparators.isEmpty()) {
                    // 已到单字符级，直接按字符滑窗硬切
                    chunks.addAll(ChunkSupport.hardWrap(piece, chunkSize, overlap));
                } else {
                    chunks.addAll(splitText(piece, chunkSize, overlap, nextSeparators));
                }
            }
        }
        if (!goodPieces.isEmpty()) {
            chunks.addAll(ChunkSupport.mergeWithOverlap(goodPieces, chunkSize, overlap));
        }
        return chunks;
    }

    /**
     * 按分隔符切分并保留分隔符（分隔符黏在前一片尾部）：用定长后瞻断言实现，
     * 分隔符为空时退化为逐字符切分。
     */
    private List<String> splitKeepSeparator(String text, String separator) {
        if (separator.isEmpty()) {
            List<String> chars = new ArrayList<>(text.length());
            for (int i = 0; i < text.length(); i++) {
                chars.add(String.valueOf(text.charAt(i)));
            }
            return chars;
        }
        String[] parts = text.split("(?<=" + Pattern.quote(separator) + ")", -1);
        return List.of(parts);
    }
}
