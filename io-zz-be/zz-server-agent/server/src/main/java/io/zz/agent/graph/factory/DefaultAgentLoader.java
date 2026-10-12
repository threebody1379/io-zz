package io.zz.agent.graph.factory;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.hash.Hashing;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import lombok.*;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * SAA Studio 强制依赖 AgentLoader bean（其 ExecutionController / AgentController 构造器注入），
 * 框架未提供默认实现，不注册会导致启动失败。
 * <p>
 * 当前未提供任何 Agent，因此 listAgents 返回空列表；后续接入 ReactAgent 后在此按名称返回即可。
 */
@Component
@RequiredArgsConstructor
public class DefaultAgentLoader {

    private final AgentDslService agentDslService;
    private final ApplicationContext applicationContext;

    private final LoadingCache<CacheKey, AgentFactory.AgentDTO> agentCache = CacheBuilder.newBuilder()
            .build(new CacheLoader<>() {
                @Override
                public AgentFactory.AgentDTO load(CacheKey key) throws Exception {
                    AgentDslService.AgentDslDTO agent = agentDslService.getByCode(key.getCode())
                            .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("Agent不存在"));
                    if (agent.getType() == AgentDsl.Type.HARNESS) {
                        throw ResultCode.INVALID_PARAMS.toException(
                                "Harness 智能体请走 harness 侧加载器，graph 侧不支持");
                    }
                    AgentFactory factory = (AgentFactory) applicationContext.getBean(agent.getType().getFactory());
                    return factory.build(agent, key.getConfig());
                }
            });


    public AgentFactory.AgentDTO loadAgentDTO(String code) {
        return loadAgentDTO(code, Map.of());
    }

    public AgentFactory.AgentDTO loadAgentDTO(String code, Map<String, Object> config) {
        return agentCache.getUnchecked(CacheKey.builder()
                .code(code)
                .configHash(Hashing.murmur3_32_fixed()
                        .hashString(JsonUtil.toJsonString(config), StandardCharsets.UTF_8)
                        .toString())
                .config(config)
                .build());
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(of = {"code", "configHash"})
    private static class CacheKey {
        String code;
        String configHash;
        Map<String, Object> config;

    }
}
