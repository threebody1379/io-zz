package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Harness 智能体配置：基于 AgentScope 2.0 HarnessAgent 的形态参数。
 * <p>
 * 复用 {@link AgentModelConfig} 的模型相关字段（systemPrompt / credentialCode / modelCode /
 * temperature / topP），并扩展 HarnessAgent 特有的开关与资源路径。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
public class HarnessConfig extends AgentModelConfig implements IAgentConfig {

    /**
     * 最大推理轮次（ReAct 循环上限），缺省 10
     */
    private Integer maxIters = 10;

    /**
     * Workspace 根目录，留空时使用 AgentScope 默认
     * （${user.dir}/.agentscope/workspace 或系统属性 agentscope.workspace）
     */
    private String workspacePath;

    // ===== HarnessAgent 能力开关（缺省值均为"开启"，对齐 HarnessAgent 默认行为）=====

    /**
     * 是否启用文件系统工具（read_file / write_file / edit_file 等）
     */
    private boolean filesystemToolsEnabled = true;

    /**
     * 是否启用 Shell 执行工具
     */
    private boolean shellToolEnabled = true;

    /**
     * 是否启用记忆工具（memory_save / memory_get / memory_search / session_search）
     */
    private boolean memoryToolsEnabled = true;

    /**
     * 是否启用 Plan 模式（只读设计阶段）
     */
    private boolean planModeEnabled = false;

    /**
     * 是否启用子 Agent 调度（task / task_output 工具）
     */
    private boolean subagentsEnabled = false;

    /**
     * Workspace 上下文最大 token 预算，缺省 8000
     */
    private Integer maxContextTokens = 8000;
}
