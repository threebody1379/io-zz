package io.zz.agent.mcp.event.inner.handler;

import io.zz.agent.mcp.event.inner.McpEventCode;
import io.zz.agent.mcp.event.inner.payload.McpServerUpsertedPayload;
import io.zz.agent.mcp.event.inner.payload.McpToolUpsertedPayload;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 * handler 别名固定格式 "onEvent@XxxHandler"，便于日志排障。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class McpHandler {
    private final EventConsumer eventConsumer;

    public void onMcpServerUpserted(Event event, EventConsumer.Context context) {
        McpServerUpsertedPayload payload = event.normalize(McpServerUpsertedPayload.class);
        log.info("mcp server upserted: {}", payload);
    }

    public void onMcpToolUpserted(Event event, EventConsumer.Context context) {
        McpToolUpsertedPayload payload = event.normalize(McpToolUpsertedPayload.class);
        log.info("mcp tool upserted: {}", payload);
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(McpEventCode.MCP_SERVER_UPSERTED, this::onMcpServerUpserted,
                "onEvent@McpHandler");
        eventConsumer.registerHandler(McpEventCode.MCP_TOOL_UPSERTED, this::onMcpToolUpserted,
                "onEvent@McpHandler");
        log.info("mcp handler registered, handler=onEvent@McpHandler");
    }
}
