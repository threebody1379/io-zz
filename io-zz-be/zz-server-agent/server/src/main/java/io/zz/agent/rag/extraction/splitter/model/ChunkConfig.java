package io.zz.agent.rag.extraction.splitter.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档分片参数：随文档持久化，分片时直接传入，无全局默认兜底。
 * <p>
 * 分片策略 {@link ChunkStrategy} 是 {@code KnowledgeDocument} 的独立字段，不在本配置内；
 * 本配置仅承载片长与重叠，均须显式给出且合法，缺失或非法时分片直接失败。单位：
 * <ul>
 *   <li>{@link ChunkStrategy#TOKEN}：{@code chunkSize / overlap} 单位为 <b>Token</b>；</li>
 *   <li>其余策略：单位为<b>字符</b>。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChunkConfig {

    /** 单片目标大小（Token 策略为 Token 数，其余为字符数） */
    private Integer chunkSize;

    /** 片间重叠大小（单位与 chunkSize 一致，必须小于 chunkSize） */
    private Integer overlap;

    public static ChunkConfig of(int chunkSize, int overlap) {
        return ChunkConfig.builder().chunkSize(chunkSize).overlap(overlap).build();
    }
}
