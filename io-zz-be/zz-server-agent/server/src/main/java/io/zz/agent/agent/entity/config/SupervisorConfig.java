package io.zz.agent.agent.entity.config;

import io.zz.agent.agent.entity.config.AgentModelConfig;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * SUPERVISOR（Supervisor 多智能体）配置：主管智能体先决策，再把任务分派给子智能体，子智能体执行完回到主管智能体，
 * 主管智能体可以继续分派或输出 {@code ["FINISH"]} 结束。
 * <p>
 * 主管智能体由本配置的模型与提示词自动构建为 ReAct 形态，其提示词由框架追加子智能体清单与调度约定：
 * 最后一条回复必须是 JSON 数组，元素为子智能体编码，例如 {@code ["worker"]}；结束时输出 {@code ["FINISH"]}。
 * <p>
 * 子智能体可通过 {@link #subAgents} 为每一个单独指定「能力描述（capability）」，
 * 该描述会在构建子智能体时作为传播上下文覆盖其自身 DSL 的 description，
 * 从而用于主管智能体分派提示词中的能力展示，不改动子智能体自身真实配置。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SupervisorConfig extends AgentModelConfig implements IAgentConfig {

    /**
     * 被主管智能体调度的子智能体列表（带可选的能力描述覆盖）。
     * code 为子智能体编码；capability 为分派提示词中展示的能力描述，为空则使用子智能体自身 description。
     */
    List<SupervisorSubAgent> subAgents;

    /**
     * 主管调度的子智能体项
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupervisorSubAgent {
        /**
         * 子智能体编码
         */
        String code;
        /**
         * 分派提示词中展示的能力描述，覆盖子智能体自身 description；可为空
         */
        String capability;
    }
}
