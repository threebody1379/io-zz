package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * SEQUENTIAL（顺序执行）配置：多个子智能体按顺序逐个执行，可选把上游结果向下传递。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SequentialConfig implements IAgentConfig {

    /**
     * 顺序执行的子智能体编码列表
     */
    List<String> subAgentCodes;

    /**
     * 上游结果向下传递方式，默认 {@link PassResultMode#NONE}
     */
    PassResultMode passResultMode;

    /**
     * {@link PassResultMode#INSTRUCTION} 时注入到下游 Agent 指令的模板，
     * {@code {output}} 占位上一个 Agent 的输出；为空取默认模板。
     */
    String passResultTemplate;

    /**
     * 是否以最后一个子智能体作为输出；为 true 时 {@code AgentDTO.finalOutputKey} 取末位子智能体编码，
     * 否则输出节点不明确，finalOutputKey 为 null。
     */
    Boolean outputLast;

    /**
     * 上游结果向下传递方式。
     */
    public enum PassResultMode {
        /**
         * 不向下传递（默认），各子智能体相互独立
         */
        NONE,
        /**
         * 子智能体以 includeContents 方式构建，上游上下文（含其输出）整体透传给下游
         */
        INCLUDE_CONTENTS,
        /**
         * 子智能体默认以自身 code 作为输出键写入状态，并把上一个输出按 {@link #passResultTemplate}
         * 注入下游 Agent 的指令（模板引用上一个 Agent 的 code）
         */
        INSTRUCTION,
    }
}
