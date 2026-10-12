package io.zz.support.event.consumer;

import com.google.common.base.Throwables;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.event.Event;
import io.zz.support.event.EventCode;
import io.zz.support.event.EventHandlerContext;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 消费消息，用法如下：
 */
@Slf4j
public class DefaultEventConsumer implements EventConsumer {
    private final EventHandlerRepository handlerRepository;

    @Builder
    public DefaultEventConsumer(EventHandlerRepository handlerRepository) {
        this.handlerRepository = Optional.ofNullable(handlerRepository).orElseGet(() -> EventHandlerRepository.builder()
                .build());
    }

    @Override
    public Boolean registerHandler(EventHandlerContext context) {
        return handlerRepository.registerHandler(context);
    }

    @Override
    public boolean onEvent(String message, Context context) {
        Event event;

        //如果header中没有eventCode. 则尝试从body里面获取
        if (context.getEventCode() == null) {
            try {
                EventCode eventCode = EventCode.of(JsonUtil.readTree(message).path("eventCodeName").asString());
                context.setEventCode(eventCode);
            } catch (Exception ex) {
                //ignore. 忽略message不是JSON的情况
            }
        }

        // 默认开启日志，如需关闭日志，在调用onEvent的时候，设置logEnable为false
        if (!handlerRepository.canHandle(context.getEventCode())) {
            // ignore due to no registering handler
            return false;
        }

        try {
            event = JsonUtil.toObject(message, Event.class);
        } catch (Exception e) {
            log.error("==MQ CONSUMER {}==, parse event error, event = {}",
                    context.getSummary(), message, e);
            return false;
        }
        Boolean handled;
        try {
            handled = handlerRepository.process(event, context);
        } catch (Exception ex) {
            //如果是继承自runtime. 直接抛出. 否则包装为runtime
            Throwables.throwIfUnchecked(ex);
            throw new RuntimeException("process event fail", ex);
        }
        return handled;
    }

    @Override
    public boolean onEvents(List<BatchEvent> events) {
        // 默认开启日志，如需关闭日志，在调用onEvent的时候，设置logEnable为false
        log.info("====MQ CONSUMER BATCH====, events={}", JsonUtil.toPrettyJsonString(events));
        Map<String, List<Event>> eventGroup = events.stream()
                .filter(e -> handlerRepository.canHandle(e.getContext().getEventCode()))
                .map(BatchEvent::toEvent)
                .collect(Collectors.groupingBy(Event::getEventCode));
        if (eventGroup.isEmpty()) {
            return false;
        }
        for (final Map.Entry<String, List<Event>> entry : eventGroup.entrySet()) {
            handlerRepository.batchProcess(entry.getValue(),
                    Context.builder()
                            .eventCode(EventCode.of(entry.getKey()))
                            .build());
        }

        return true;
    }
}
