package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * PARALLEL（并行执行）配置：多个子智能体同时执行，结果按 {@link MergeStrategy} 合并。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParallelConfig implements IAgentConfig {

    /**
     * 并行执行的子智能体编码列表（2~10 个，且子智能体必须是 ReAct / A2A 这类可独立成节点的形态）
     */
    List<String> subAgentCodes;

    /**
     * 结果合并策略，默认 {@link MergeStrategy#DEFAULT}
     */
    MergeStrategy mergeStrategy;

    /**
     * {@link MergeStrategy#CONCATENATION} 时的拼接分隔符，默认换行
     */
    String separator;

    /**
     * 最大并发数，为空表示不限制
     */
    Integer maxConcurrency;

    /**
     * 合并 agent 编码：配置后，最终构建会以「并行体 + 该合并 agent」组成一个 SequentialAgent 返回，
     * 即把并行结果作为上下文传给合并 agent 做最终汇总，{@code AgentDTO.finalOutputKey} 取该编码；
     * 为空时直接返回并行体。
     */
    String mergeAgentCode;

    public enum MergeStrategy {
        /**
         * 合并为 Map：子智能体输出键 -> 输出
         */
        DEFAULT,
        /**
         * 合并为 List：只取各子智能体的输出值
         */
        LIST,
        /**
         * 拼接为字符串
         */
        CONCATENATION,
    }
}
