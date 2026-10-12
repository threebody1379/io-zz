package io.zz.agent.graph.factory;

import com.alibaba.cloud.ai.graph.agent.Agent;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.service.AgentDslService;

import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

public interface AgentFactory {

    /**
     * 构建智能体，并返回其自身输出键（outputKey）与最终输出键（finalOutputKey）。
     *
     * @param agentDsl 智能体配置
     * @param config   传播上下文（由父编排体注入，默认实例传空 Map）
     * @return 含运行期 {@link Agent}、形态 {@code type}、自身输出键 {@code outputKey}
     *         与最终输出键 {@code finalOutputKey} 的 {@link AgentDTO}
     */
    AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config);

    /**
     * 构建产物：运行期 {@link Agent}、形态、自身输出键与最终输出键。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AgentDTO {
        /**
         * 运行期智能体（编排体或叶子节点）
         */
        Agent agent;

        String agentCode;

        /**
         * 智能体形态
         */
        AgentDsl.Type type;

        String outputKey;

        String finalOutputKey;
    }

}
