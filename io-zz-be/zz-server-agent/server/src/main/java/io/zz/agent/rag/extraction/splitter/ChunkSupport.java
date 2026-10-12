package io.zz.agent.rag.extraction.splitter;

import io.zz.agent.rag.extraction.splitter.model.TextChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * 分片器公共工具：小块聚合（带重叠）、超长文本硬切窗、文本分片包装。
 */
final class ChunkSupport {

    private ChunkSupport() {
    }

    /**
     * 将有序小块贪心聚合为不超过 chunkSize 的大块；切片后保留尾部总长 ≤ overlap 的小块
     * 作为下一片的重叠上下文（LangChain 递归切分同款规则）。
     * <p>
     * 单个小块自身超长时允许超长出片（交由更细粒度分隔符 / 硬切窗处理）。
     *
     * @param pieces    已保留分隔符的有序小块
     * @param chunkSize 单片目标长度
     * @param overlap   片间重叠长度，必须 {@code < chunkSize}
     */
    static List<String> mergeWithOverlap(List<String> pieces, int chunkSize, int overlap) {
        List<String> chunks = new ArrayList<>();
        List<String> current = new ArrayList<>();
        int currentLen = 0;
        for (String piece : pieces) {
            if (!current.isEmpty() && currentLen + piece.length() > chunkSize) {
                chunks.add(String.join("", current));
                // 弹出头部小块，直到保留下来的尾部长度 <= overlap
                while (!current.isEmpty() && currentLen - current.get(0).length() > overlap) {
                    currentLen -= current.remove(0).length();
                }
            }
            current.add(piece);
            currentLen += piece.length();
        }
        if (!current.isEmpty()) {
            chunks.add(String.join("", current));
        }
        return chunks;
    }

    /**
     * 字符级滑动窗口硬切（用于任何分隔符都无法再切分的超长文本），片间按 overlap 重叠。
     */
    static List<String> hardWrap(String text, int chunkSize, int overlap) {
        List<String> chunks = new ArrayList<>();
        int n = text.length();
        int step = Math.max(chunkSize - overlap, 1);
        for (int start = 0; start < n; start += step) {
            int end = Math.min(start + chunkSize, n);
            String piece = text.substring(start, end).strip();
            if (!piece.isEmpty()) {
                chunks.add(piece);
            }
            if (end == n) {
                break;
            }
        }
        return chunks;
    }

    /** 包装为无附加元数据的 {@link TextChunk} */
    static List<TextChunk> wrap(List<String> texts) {
        List<TextChunk> chunks = new ArrayList<>(texts.size());
        for (String text : texts) {
            chunks.add(TextChunk.builder().text(text).build());
        }
        return chunks;
    }
}
