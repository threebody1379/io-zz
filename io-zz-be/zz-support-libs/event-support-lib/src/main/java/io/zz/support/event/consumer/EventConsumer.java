package io.zz.support.event.consumer;

import com.google.common.base.Charsets;
import com.google.common.base.Splitter;
import com.google.common.base.Strings;
import com.google.common.base.Supplier;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Sets;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.TraceUtils;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.event.*;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.CollectionUtils;

import java.nio.charset.StandardCharsets;
import java.util.*;

public interface EventConsumer {

    /**
     * 注册EventHandler
     *
     * @return EventHandlerRepository
     */
    Boolean registerHandler(EventHandlerContext context);

    /**
     * 注册EventHandler
     *
     * @param eventCode    event类型的唯一标示
     * @param eventHandler eventHandler
     * @param name         handler别名
     * @return EventHandlerRepository
     */
    default Boolean registerHandler(IEventCode eventCode, EventHandler eventHandler, String name) {
        return registerHandler(EventHandlerContext.builder()
                .eventCode(eventCode)
                .eventHandler(eventHandler)
                .name(name)
                .build());
    }

    /**
     * 为多个eventCodes注册一个eventHandler
     *
     * @param eventCodes   list of eventCode
     * @param eventHandler eventHandler
     * @param name         handler别名
     * @return EventHandlerRepository
     */
    default Boolean registerHandlers(List<IEventCode> eventCodes, EventHandler eventHandler, String name) {
        eventCodes.forEach(e -> registerHandler(e, eventHandler, name));
        return true;
    }

    /**
     * /**
     * message的处理方法
     *
     * @param message message
     * @return 如果事件被handler处理返回true, 否则返回false
     * @Param ext 扩展信息.
     */
    boolean onEvent(String message, Context context);

    /**
     * /**
     * message的批量处理方法
     *
     * @param batchEvents message
     * @return 如果事件被handler处理返回true, 否则返回false
     * @Param ext 扩展信息.
     */
    default boolean onEvents(List<BatchEvent> batchEvents) {
        throw new UnsupportedOperationException();
    }

    @Getter
    @NoArgsConstructor
    class Context {
        @Setter
        private EventCode eventCode;
        private String traceId;
        private String msgId;
        private String topic;

        private Map<String, byte[]> headers;

        /**
         * 返回消息消费者offset与全部消息offset之间的差.
         */
        private transient Supplier<Long> lagSupplier;

        @Builder
        public Context(IEventCode eventCode, String msgId, Map<String, byte[]> headers,
                       Supplier<Long> lagSupplier, String topic) {
            this.headers = Optional.ofNullable(headers).orElse(ImmutableMap.of());

            this.eventCode = EventCode.of(Objects.requireNonNull(Optional.ofNullable(eventCode.getEventCodeName())
                    .orElseGet(() -> getHeaders().containsKey(EventHeaders.EVENT_CODE)
                            ? new String(getHeaders().get(EventHeaders.EVENT_CODE), StandardCharsets.UTF_8)
                            : null)));

            this.topic = Strings.nullToEmpty(topic);
            this.msgId = Strings.nullToEmpty(msgId);

            this.lagSupplier = lagSupplier;
            if (!CollectionUtils.isEmpty(headers) && headers.containsKey(EventHeaders.TRACE_ID)) {
                this.traceId = new String(headers.get(EventHeaders.TRACE_ID), StandardCharsets.UTF_8);
            }
            if (Strings.isNullOrEmpty(this.traceId)) {
                this.traceId = UUIDBuilder.generateShortUuid();
            }
            TraceUtils.putTraceId(this.traceId);
        }

        public Set<String> getTriggerHandlerKeys() {
            if (getHeaders().containsKey(EventHeaders.TRIGGER_HANDLER_KEYS)) {
                return Sets.newHashSet(Splitter.on(",").trimResults().omitEmptyStrings()
                        .splitToList(new String(getHeaders().get(EventHeaders.TRIGGER_HANDLER_KEYS), Charsets.UTF_8)));
            }
            return ImmutableSet.of();
        }

        public String getSummary() {
            return String.format("%s %s %s", getEventCode().getEventCodeName(), getMsgId(), getTraceId());
        }
    }

    @Builder
    @Getter
    class BatchEvent {
        private String message;
        private Context context;

        public EventCode getEventCode() {
            return context.getEventCode();
        }

        public Event toEvent() {
            try {
                return JsonUtil.toObject(message, Event.class);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }
}
