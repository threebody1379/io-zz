package io.zz.support.event.producer;

import com.google.common.base.Preconditions;
import com.google.common.base.Strings;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.event.Event;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.util.MimeTypeUtils;

import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

@Slf4j
public class RocketMQEventProducer extends AbstractEventProducer<RocketMQEventProducer.RocketMQMessageMeta> {
    private final RocketMQTemplate rocketMQTemplate;
    /**
     * 一个扩展点.让外部可以在发送消息后做特殊逻辑处理. 比如发送消息统计, 消息元数据监控
     */
    private final BiConsumer<Event, Context<RocketMQMessageMeta>> sendCallback;

    public RocketMQEventProducer(RocketMQTemplate rocketMQTemplate,
                                 AppRuntime appRuntime,
                                 Context<RocketMQMessageMeta> defaultContext,
                                 BiConsumer<Event, Context<RocketMQMessageMeta>> sendCallback) {
        super(defaultContext,appRuntime);
        this.sendCallback = sendCallback;
        this.rocketMQTemplate = rocketMQTemplate;
        // 设置默认的Destination，格式：topic:tag
        this.rocketMQTemplate.setDefaultDestination(defaultContext.getMeta().buildDestination(StringUtils.EMPTY));
    }

    @Override
    public BiConsumer<Event, Context<RocketMQMessageMeta>> getSender() {
        return (event, context) -> {

            String destination = context.getMeta().buildDestination(event.getEventCode());
            String eventText = event.toJsonString();
            MessageBuilder<?> messageBuilder = null;
            if (BooleanUtils.isTrue(context.getSendAsJSONObject())) {
                // 做一次toJSONString，再转回json，统一json序列化，避免日期类型的序列化不一致导致的问题
                messageBuilder = MessageBuilder.withPayload(JsonUtil.toObject(eventText, Map.class));
                messageBuilder.setHeader(MessageHeaders.CONTENT_TYPE, MimeTypeUtils.APPLICATION_JSON_VALUE);
            } else {
                messageBuilder = MessageBuilder.withPayload(eventText);
            }
            messageBuilder.copyHeaders(context.getHeaders());

            String shardingKey = getMessageShardingKey(event, context);
            SendCallback callback = new SendCallback() {
                @Override
                public void onSuccess(SendResult sendResult) {
                    log.info("==MQ PRODUCER {} {} {} {} {}== {}",
                            context.getSyncSending() ? "SYNC" : "ASYNC", event.getEventCode(), sendResult.getMsgId(),
                            context.getTraceId(), sendResult.getMessageQueue().getQueueId(),
                            eventText);
                    if (sendCallback != null) {
                        sendCallback.accept(event, context);
                    }
                }

                @Override
                public void onException(Throwable throwable) {
                    log.error("==MQ PRODUCER ERROR-{}! event={} context={}",
                            context.getSyncSending() ? "SYNC" : "ASYNC", eventText, context, throwable);
                    if (context.getExceptionHandler() != null) {
                        context.getExceptionHandler().accept(ExceptionContext.<RocketMQMessageMeta>builder()
                                .context(context).event(event).throwable(throwable).build());
                    }
                }
            };

            if (context.getSyncSending()) {
                // 同步发送
                doSyncSend(destination, messageBuilder, shardingKey, callback, context.getMeta().getDelayLevel());
            } else {
                // 异步发送
                doAsyncSend(destination, messageBuilder, shardingKey, callback, context.getMeta().getDelayLevel());
            }
        };
    }


    private void doSyncSend(String destination, MessageBuilder<?> messageBuilder,
                            String shardingKey, SendCallback callback, Integer delayLevel) {
        try {
            SendResult sendResult;
            if (delayLevel != null) {
                sendResult = rocketMQTemplate.syncSend(destination, messageBuilder.build(), 10000L, delayLevel);
            } else {
                // 同步发送超时时间支持在properties中设置
                sendResult = rocketMQTemplate.syncSendOrderly(destination, messageBuilder.build(), shardingKey);
            }
            callback.onSuccess(sendResult);
        } catch (Throwable e) {
            callback.onException(e);
            // 异常需要抛出，便于外部感知
            throw new RuntimeException(e);
        }
    }

    private void doAsyncSend(String destination, MessageBuilder<?> messageBuilder,
                             String shardingKey, SendCallback callback, Integer delayLevel) {
        if (delayLevel != null) {
            rocketMQTemplate.asyncSend(destination, messageBuilder.build(), callback, 10000L, delayLevel);
        } else {
            // 异步发送
            rocketMQTemplate.asyncSendOrderly(destination, messageBuilder.build(), shardingKey, callback);
        }
    }

    /**
     * 根据shardingKey获取MessageQueueSelector
     * rocketMQTemplate暂不支持直接设置shardingKey，使用此方法一样能实现目的：https://github.com/apache/rocketmq-spring/issues/123
     *
     */
    private String getMessageShardingKey(Event event, Context<RocketMQMessageMeta> context) {
        String shardingKey = context.getMeta().getShardingKey();

        if (Strings.isNullOrEmpty(shardingKey)) {
            return "";
        }
        return shardingKey;
    }

    @NoArgsConstructor
    @Getter
    @ToString
    public static class RocketMQMessageMeta {
        private String topic;

        /**
         * 可选，发送消息时可以指定tag，以便在消费时过滤
         */
        private String tag;

        /**
         * 可选，相同shardingKey的消息会分配到同一个messageQueue，以此来保证有序性
         */
        private String shardingKey;

        /**
         * 可选如果强制指定了, 直接使用
         */
        private String destination;

        /**
         * 延迟级别
         */
        private Integer delayLevel;

        @Builder
        public RocketMQMessageMeta(String topic, String tag, String shardingKey, String destination, Integer delayLevel) {
            Preconditions.checkArgument(!Strings.isNullOrEmpty(topic), "topic不能为空");
            this.topic = topic;
            this.tag = tag;
            this.shardingKey = shardingKey;
            this.destination = destination;
            this.delayLevel = delayLevel;
        }

        private String buildDestination(String eventName) {
            if (!Strings.isNullOrEmpty(destination)) {
                return destination;
            }
            return String.format("%s:%s", topic, Strings.nullToEmpty(Optional.ofNullable(tag).orElse(eventName)));
        }
    }
}
