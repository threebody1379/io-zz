package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.agent.a2a.A2aRemoteAgent;
import com.alibaba.cloud.ai.graph.agent.a2a.AgentCardProvider;
import com.alibaba.cloud.ai.graph.agent.a2a.AgentCardWrapper;
import io.a2a.A2A;
import io.a2a.spec.AgentCard;
import io.zz.agent.agent.entity.config.A2aConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class A2aAgentFactory extends AbstractAgentFactory implements AgentFactory {

    @Override
    public AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {

        A2aConfig a2aConfig = convertConfig(agentDsl.getConfig(), A2aConfig.class);
        if (a2aConfig == null || !StringUtils.hasText(a2aConfig.getUrl())) {
            throw ResultCode.INVALID_PARAMS.toException("A2A智能体必须配置AgentCard地址");
        }

        A2aRemoteAgent.Builder builder = A2aRemoteAgent.builder()
                .name(agentDsl.getCode())
                .description(resolveDescription(agentDsl, config))
                .instruction(a2aConfig.getSystemPrompt())
                .agentCardProvider(buildAgentCardProvider(a2aConfig));
        // 以自身 code 作为输出键，使自身输出可直接作为状态键取回
        String outputKey = agentDsl.getCode();
        builder.outputKey(outputKey);
        if (a2aConfig.getShareState() != null) {
            builder.shareState(a2aConfig.getShareState());
        }

        Agent built = builder.build();
        // A2A 为远程叶子形态，无本地下层子智能体
        return AgentFactory.AgentDTO.builder()
                .agent(built)
                .type(agentDsl.getType())
                .agentCode(agentDsl.getCode())
                .outputKey(outputKey)
                .finalOutputKey(null)
                .build();
    }

    /**
     * 构建 AgentCard 提供者：支持自定义卡片路径（{@link A2aConfig#getAgentCardPath()}），
     * 为空时使用 A2A 协议默认路径 {@code /.well-known/agent.json}。
     * <p>
     * 框架自带的 {@code RemoteAgentCardProvider} 把卡片路径写死为默认值，
     * 无法适配服务端只在其它路径（如 {@code /.well-known/agent-card.json}）暴露卡片的场景，故此处自行取卡。
     */
    private AgentCardProvider buildAgentCardProvider(A2aConfig a2aConfig) {
        return () -> {
            try {
                AgentCard card = A2A.getAgentCard(a2aConfig.getUrl(), a2aConfig.getAgentCardPath(), null);
                // 与服务端协商扩展卡片：公开卡片声明支持时再取扩展卡片（与框架默认行为保持一致）
                if (card.supportsAuthenticatedExtendedCard()) {
                    Map<String, String> authHeaders = Map.of("Authorization", "Bearer dummy-token-for-extended-card");
                    card = A2A.getAgentCard(a2aConfig.getUrl(), "/agent/authenticatedExtendedCard", authHeaders);
                }
                return new AgentCardWrapper(card);
            }
            catch (Exception e) {
                throw new RuntimeException("获取 A2A AgentCard 失败: url=" + a2aConfig.getUrl()
                        + ", agentCardPath=" + a2aConfig.getAgentCardPath(), e);
            }
        };
    }
}
