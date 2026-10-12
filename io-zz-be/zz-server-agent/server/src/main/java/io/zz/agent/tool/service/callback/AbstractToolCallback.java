package io.zz.agent.tool.service.callback;

import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 用户自定义工具回调的统一基类。
 * <p>
 * 所有自定义工具（HTTP / 后续其他类型）的"工具定义"构造逻辑一致：都需对 name / inputSchema 做
 * 规整，以符合 OpenAI 兼容模型网关（如 scnet）的严格校验，否则模型返回 400。
 * 该逻辑在此统一实现，子类只需：
 * <ul>
 *   <li>在构造时把 (rawName, description, inputSchema) 传给 {@link #AbstractToolCallback(String, String, Map)}；</li>
 *   <li>实现 {@link #call(String)} 的运行时执行逻辑。</li>
 * </ul>
 * 新增工具类型时：在 {@code Tool.Type} 增加常量并重写 {@code toToolCallback} 指向新的子类即可，
 * 定义规整自动复用，不必每个类型各写一遍。
 */
@Slf4j
public abstract class AbstractToolCallback implements ToolCallback {

    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final ToolDefinition toolDefinition;

    /**
     * 构造并规整工具定义。
     *
     * @param rawName      原始工具名（可能含中文/空格，需规整）
     * @param description  工具描述（为空时回退为规整后的 name）
     * @param inputSchema  入参 JSON Schema（可为空，自动补 type:object）
     */
    protected AbstractToolCallback(String rawName, String description, Map<String, Object> inputSchema) {
        String name = sanitizeName(rawName);
        this.toolDefinition = ToolDefinition.builder()
                .name(name)
                .description(description == null || description.isBlank() ? name : description)
                .inputSchema(normalizeInputSchema(inputSchema))
                .build();
        log.info("构建自定义工具回调, name={}, 原始name={}, inputSchema={}", name, rawName, inputSchema);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return toolDefinition;
    }

    /**
     * OpenAI 兼容接口要求工具名为 {@code ^[A-Za-z0-9_-]{1,64}$}。
     * 用户录入的中文/空格/点号等会导致模型返回 400，这里兜底规整：非法字符替换为下划线、超长截断，
     * 规整后仍不合法则回退为带 hash 的默认名，并告警。
     */
    protected static String sanitizeName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "tool";
        }
        String sanitized = rawName.trim().replaceAll("[^A-Za-z0-9_-]", "_");
        if (sanitized.length() > 64) {
            sanitized = sanitized.substring(0, 64);
        }
        if (!NAME_PATTERN.matcher(sanitized).matches()) {
            sanitized = "tool_" + sanitized.hashCode();
        }
        if (!sanitized.equals(rawName)) {
            log.warn("工具名[{}]不符合模型接口要求(^[A-Za-z0-9_-]{1,64}$)，已规整为[{}]", rawName, sanitized);
        }
        return sanitized;
    }

    /**
     * 兜底 inputSchema：确保根节点存在 {@code type: "object"}（网关常见强制要求），缺省时给空对象结构。
     * 原始为空 Map 时也给 {@code {"type":"object"}}，避免部分网关以无参结构判定失败。
     */
    protected static String normalizeInputSchema(Map<String, Object> inputSchema) {
        Map<String, Object> schema = inputSchema == null || inputSchema.isEmpty()
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(inputSchema);
        Object type = schema.get("type");
        if (!(type instanceof String s) || s.isBlank()) {
            schema.put("type", "object");
        }
        return JsonUtil.toJsonString(schema);
    }
}
