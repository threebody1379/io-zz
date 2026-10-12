package io.zz.agent.graph.factory.impl.loop;

import io.zz.agent.agent.entity.config.LoopConfig;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.util.CollectionUtils;

import java.util.List;

/**
 * LOOP 策略的公共辅助：按 {@link LoopConfig.MessageSource} 从消息列表中取文本。
 */
final class LoopMessages {

    private LoopMessages() {
    }

    /**
     * 取指定来源消息的文本，消息列表为空或来源未命中时返回 {@code null}。
     */
    static String text(List<Message> messages, LoopConfig.MessageSource source) {
        if (CollectionUtils.isEmpty(messages)) {
            return null;
        }
        LoopConfig.MessageSource target = source == null ? LoopConfig.MessageSource.LAST : source;
        return switch (target) {
            case LAST -> messages.get(messages.size() - 1).getText();
            case FIRST -> messages.get(0).getText();
            case LAST_USER -> {
                String text = null;
                for (int i = messages.size() - 1; i >= 0; i--) {
                    if (messages.get(i) instanceof UserMessage) {
                        text = messages.get(i).getText();
                        break;
                    }
                }
                yield text;
            }
        };
    }

    /**
     * 去除 LLM 常见的 ```json ... ``` 代码块包裹，便于解析 JSON。
     */
    static String stripCodeFence(String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewline = trimmed.indexOf('\n');
        if (firstNewline < 0) {
            return trimmed;
        }
        String body = trimmed.substring(firstNewline + 1);
        int endFence = body.lastIndexOf("```");
        if (endFence >= 0) {
            body = body.substring(0, endFence);
        }
        return body.trim();
    }
}
