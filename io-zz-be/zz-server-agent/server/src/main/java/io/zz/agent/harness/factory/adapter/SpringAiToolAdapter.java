package io.zz.agent.harness.factory.adapter;

import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Map;

/**
 * Spring AI {@link ToolCallback} → AgentScope {@link AgentTool} 适配器。
 * <p>
 * 桥接两侧接口差异：
 * <ul>
 *   <li>Spring AI：{@code call(String jsonInput)} 入参是参数字符串，{@code getToolDefinition().inputSchema()}
 *       是 JSON Schema 字符串；</li>
 *   <li>AgentScope：{@code callAsync(ToolCallParam)} 入参是已解析的 {@code Map}，{@code getParameters()}
 *       是 JSON Schema 的 {@code Map} 形态。</li>
 * </ul>
 * 因此适配器做两次序列化转换：定义侧把 JSON Schema 字符串解析为 Map，调用侧把参数 Map 序列化为字符串
 * 再委托给原始 {@link ToolCallback}。
 */
@Slf4j
public class SpringAiToolAdapter implements AgentTool {

    private final ToolCallback delegate;
    private final Map<String, Object> parameters;

    public SpringAiToolAdapter(ToolCallback delegate) {
        this.delegate = delegate;
        String schema = delegate.getToolDefinition().inputSchema();
        this.parameters = parseSchema(schema);
    }

    @Override
    public String getName() {
        return delegate.getToolDefinition().name();
    }

    @Override
    public String getDescription() {
        return delegate.getToolDefinition().description();
    }

    @Override
    public Map<String, Object> getParameters() {
        return parameters;
    }

    @Override
    public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
        return Mono.fromCallable(() -> {
                    String inputJson = param.getInput() == null
                            ? "{}"
                            : JsonUtil.toJsonString(param.getInput());
                    return delegate.call(inputJson);
                })
                .subscribeOn(Schedulers.boundedElastic())
                .map(ToolResultBlock::text)
                .onErrorResume(e -> {
                    log.warn("harness tool [{}] call failed", getName(), e);
                    return Mono.just(ToolResultBlock.error(
                            e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
                });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseSchema(String schema) {
        if (schema == null || schema.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = JsonUtil.toObject(schema, Map.class);
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            log.warn("parse tool inputSchema failed, schema={}", schema, e);
            return Map.of();
        }
    }
}
