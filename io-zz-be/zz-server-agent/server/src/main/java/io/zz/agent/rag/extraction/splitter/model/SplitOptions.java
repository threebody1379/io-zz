package io.zz.agent.rag.extraction.splitter.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 分片选项。字段为 null 时由 {@code ExtractionService} 按策略填充默认值：
 * <ul>
 *   <li>{@link ChunkStrategy#TOKEN}：{@code chunkSize / overlap} 单位为 <b>Token</b>（默认 512 / 64）；</li>
 *   <li>其余策略：单位为<b>字符</b>（默认 1000 / 200）。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SplitOptions {

    /** 分片策略，null 使用全局默认 {@code recursive_character} */
    private ChunkStrategy strategy;

    /** 单片目标大小（Token 策略为 Token 数，其余为字符数） */
    private Integer chunkSize;

    /** 片间重叠大小（单位与 chunkSize 一致），必须小于 chunkSize */
    private Integer overlap;

    public static SplitOptions of(ChunkStrategy strategy) {
        return SplitOptions.builder().strategy(strategy).build();
    }

    public static SplitOptions of(ChunkStrategy strategy, int chunkSize, int overlap) {
        return SplitOptions.builder().strategy(strategy).chunkSize(chunkSize).overlap(overlap).build();
    }
}
