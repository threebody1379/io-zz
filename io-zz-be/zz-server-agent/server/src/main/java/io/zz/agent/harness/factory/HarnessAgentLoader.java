package io.zz.agent.harness.factory;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.agentscope.harness.agent.HarnessAgent;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * HarnessAgent 加载器：按 agentCode 从 DSL 构建并缓存 {@link HarnessAgent}。
 * <p>
 * HarnessAgent 是<b>线程安全的进程级单例</b>（按 sessionId 隔离状态、同会话串行），
 * 因此缓存粒度为 agentCode，不复用 graph 侧按 configHash 分桶的策略。
 */
@Component
@RequiredArgsConstructor
public class HarnessAgentLoader {

    private final AgentDslService agentDslService;
    private final ApplicationContext applicationContext;

    private final LoadingCache<String, HarnessAgent> agentCache = CacheBuilder.newBuilder()
            .build(new CacheLoader<>() {
                @Override
                public HarnessAgent load(String code) {
                    AgentDslService.AgentDslDTO agent = agentDslService.getByCode(code)
                            .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("Agent不存在"));
                    HarnessAgentFactory factory = applicationContext.getBean(HarnessAgentFactory.class);
                    return factory.build(agent, Map.of());
                }
            });

    public HarnessAgent load(String agentCode) {
        return agentCache.getUnchecked(agentCode);
    }
}
