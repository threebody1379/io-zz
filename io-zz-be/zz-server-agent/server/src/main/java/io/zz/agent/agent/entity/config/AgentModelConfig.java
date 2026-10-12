package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 需要本地大模型的智能体形态（ReAct / LLM 路由 / Supervisor）共享的模型配置。
 * <p>
 * 这些字段原本放在 {@code agent} 主表，但只有上述形态才需要，且随形态差异较大，
 * 故抽到各 {@code *Config} 的基类里，避免主表为不需要它们的形态（Loop / Parallel 等）预留空列。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AgentModelConfig {

    /**
     * 系统提示词（instruction / systemPrompt）
     */
    private String systemPrompt;

    /**
     * 关联凭证编码 {@code credential.code}
     */
    private String credentialCode;

    /**
     * 关联模型编码 {@code credential_model.code}
     */
    private String modelCode;

    /**
     * 采样温度，为空时用模型默认值
     */
    private BigDecimal temperature;

    /**
     * 核采样 topP，为空时用模型默认值
     */
    private BigDecimal topP;
}
