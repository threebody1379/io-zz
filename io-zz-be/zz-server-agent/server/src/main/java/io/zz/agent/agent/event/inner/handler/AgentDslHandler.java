package io.zz.agent.agent.event.inner.handler;

import io.zz.agent.agent.event.inner.AgentEventCode;
import io.zz.agent.agent.event.inner.payload.AgentDslUpsertedPayload;
import io.zz.agent.agent.event.inner.payload.AgentUserSessionUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@XxxHandler"，便于日志排障。
 * <p>
 * 智能体配置变更后，运行时（AgentFactory / AgentLoader）的缓存失效逻辑挂在这里。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentDslHandler {
    private final EventConsumer eventConsumer;

    public void onAgentUpserted(Event event, EventConsumer.Context context) {
        AgentDslUpsertedPayload payload = event.normalize(AgentDslUpsertedPayload.class);
        log.info("agent upserted: {}", payload);
    }

    public void onAgentUserSessionUpserted(Event event, EventConsumer.Context context) {
        AgentUserSessionUpsertedPayload payload = event.normalize(AgentUserSessionUpsertedPayload.class);
        log.info("agent user session upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(AgentEventCode.AGENT_UPSERTED, this::onAgentUpserted,
                "onEvent@AgentDslHandler");
        eventConsumer.registerHandler(AgentEventCode.AGENT_USER_SESSION_UPSERTED, this::onAgentUserSessionUpserted,
                "onEvent@AgentDslHandler");
        log.info("agent handler registered, handler=onEvent@AgentDslHandler");
    }
}
