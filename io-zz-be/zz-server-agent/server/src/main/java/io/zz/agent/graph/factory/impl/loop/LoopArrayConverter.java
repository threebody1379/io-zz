package io.zz.agent.graph.factory.impl.loop;

import io.zz.agent.agent.entity.config.LoopConfig;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.core.convert.converter.Converter;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;

import java.util.List;

/**
 * ARRAY 模式的数组提取器：从指定消息文本中解析出待遍历的 JSON 数组。
 * <p>
 * 取值来源与字段路径由 {@link LoopConfig.ArraySource} 配置；解析失败或结果不是数组时返回 {@code null}，
 * 由框架的 ArrayLoopStrategy 走 "Invalid json array format" 的优雅结束分支（不抛异常）。
 */
@Slf4j
public class LoopArrayConverter implements Converter<List<Message>, List<?>> {

    private final LoopConfig.ArraySource source;

    public LoopArrayConverter(LoopConfig.ArraySource source) {
        this.source = source;
    }

    @Override
    public List<?> convert(List<Message> messages) {
        String text = LoopMessages.text(messages, source == null ? null : source.getSource());
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            JsonNode node = JsonUtil.readTree(LoopMessages.stripCodeFence(text));
            String path = source == null ? null : source.getPath();
            if (path != null && !path.isBlank()) {
                for (String segment : path.trim().split("\\.")) {
                    if (!StringUtils.hasText(segment) || node == null) {
                        return null;
                    }
                    node = node.get(segment);
                }
            }
            if (node == null || !node.isArray()) {
                return null;
            }
            return JsonUtil.convert(node, List.class);
        } catch (Exception e) {
            log.warn("Loop ARRAY 模式解析 JSON 数组失败: {}", e.getMessage());
            return null;
        }
    }
}
