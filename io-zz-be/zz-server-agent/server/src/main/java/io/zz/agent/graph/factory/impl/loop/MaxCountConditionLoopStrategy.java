package io.zz.agent.graph.factory.impl.loop;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.flow.agent.loop.LoopStrategy;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 可配置兜底次数的 CONDITION 循环策略。
 * <p>
 * 语义与框架内置的 {@code ConditionLoopStrategy} 一致（predicate 命中即结束循环），
 * 区别在于最大循环次数可由配置指定（默认 {@link LoopStrategy#ITERABLE_ELEMENT_COUNT}），
 * 达到上限时结束循环并注入一条提示消息，避免条件始终不满足导致无限循环。
 */
public class MaxCountConditionLoopStrategy implements LoopStrategy {

    private final Predicate<List<Message>> messagePredicate;

    private final int maxCount;

    public MaxCountConditionLoopStrategy(Predicate<List<Message>> messagePredicate, int maxCount) {
        this.messagePredicate = messagePredicate;
        this.maxCount = Math.max(1, Math.min(maxCount, maxLoopCount()));
    }

    @Override
    public Map<String, Object> loopInit(OverAllState state) {
        return Map.of(loopCountKey(), 0, loopFlagKey(), true);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> loopDispatch(OverAllState state) {
        List<Message> messages = (List<Message>) state.value(LoopStrategy.MESSAGE_KEY).orElse(List.of());
        if (messagePredicate.test(messages)) {
            return Map.of(loopFlagKey(), false);
        }
        int count = state.value(loopCountKey(), maxCount);
        if (count < maxCount) {
            return Map.of(loopCountKey(), count + 1, loopFlagKey(), true);
        }
        return Map.of(LoopStrategy.MESSAGE_KEY, new SystemMessage("Max loop count reached"), loopFlagKey(), false);
    }
}
