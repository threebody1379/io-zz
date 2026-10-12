package io.zz.agent.graph.factory.impl.loop;

import io.zz.agent.agent.entity.config.LoopConfig;
import org.springframework.ai.chat.messages.Message;

import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * CONDITION 模式的终止判定：对指定来源的消息文本按 {@link LoopConfig.Match} 匹配，命中即返回 {@code true}（退出循环）。
 * <p>
 * 具体取值来源、匹配方式与是否取反由 {@link LoopConfig.Condition} 配置。
 */
public class LoopConditionPredicate implements Predicate<List<Message>> {

    private final LoopConfig.Condition condition;

    /**
     * {@link LoopConfig.Match#REGEX} 时预编译的正则，其它匹配方式为 null
     */
    private final Pattern pattern;

    public LoopConditionPredicate(LoopConfig.Condition condition) {
        this.condition = condition;
        this.pattern = condition.getMatch() == LoopConfig.Match.REGEX
                ? Pattern.compile(condition.getValue())
                : null;
    }

    @Override
    public boolean test(List<Message> messages) {
        String text = LoopMessages.text(messages, condition.getSource());
        if (text == null) {
            return false;
        }
        String expected = condition.getValue();
        String trimmed = text.trim();
        LoopConfig.Match match = condition.getMatch() == null ? LoopConfig.Match.CONTAINS : condition.getMatch();
        boolean matched = switch (match) {
            case CONTAINS -> text.contains(expected);
            case EQUALS -> trimmed.equals(expected);
            case STARTS_WITH -> trimmed.startsWith(expected);
            case ENDS_WITH -> trimmed.endsWith(expected);
            case REGEX -> pattern.matcher(text).find();
        };
        return Boolean.TRUE.equals(condition.getNegate()) != matched;
    }
}
