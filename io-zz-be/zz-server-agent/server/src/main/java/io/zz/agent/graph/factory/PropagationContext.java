package io.zz.agent.graph.factory;

import io.zz.support.common.json.JsonUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Agent 构建期传播上下文：描述子 Agent 作为流程节点时与上游的上下文传递方式。
 * <p>
 * 由流程类 Agent（如 SEQUENTIAL）在构建子 Agent 时，以 {@code build(agentDsl, config)} 的
 * config 参数（Map）透传，各 AgentFactory 通过 {@link #from(Map)} 解析后按需应用。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PropagationContext {

    /**
     * 是否透传上游消息（框架 includeContents 开关）
     */
    private Boolean includeContents;

    /**
     * 指令覆盖：存在时优先作为 Agent 的运行指令（instruction），
     * 不存在时回退到系统配置中的 systemPrompt
     */
    private String instruction;

    /**
     * 能力描述覆盖：父流程（如 LLM 路由）加载子 Agent 时，可在此指定专用于
     * 路由展示的能力描述，覆盖子 Agent 自身 DSL 的 description；
     * 仅在父流程构建子 Agent 的上下文传播中生效，不影响子 Agent 自身真实配置。
     */
    private String description;

    /**
     * 从构建参数解析传播上下文
     */
    public static PropagationContext from(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return new PropagationContext();
        }
        return JsonUtil.toObject(config, PropagationContext.class);
    }

    /**
     * 转换为构建参数
     */
    public Map<String, Object> toConfig() {
        return JsonUtil.toMap(JsonUtil.toJsonString(this));
    }
}
