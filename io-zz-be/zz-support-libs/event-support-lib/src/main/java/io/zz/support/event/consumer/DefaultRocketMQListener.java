package io.zz.support.event.consumer;

import com.google.common.base.Preconditions;
import com.google.common.collect.Maps;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageConst;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.core.RocketMQListener;

import java.util.Map;
import java.util.Optional;

@Slf4j
public class DefaultRocketMQListener implements RocketMQListener<MessageExt> {

    @Getter
    protected EventConsumer eventConsumer;

    @Builder
    public DefaultRocketMQListener(EventConsumer eventConsumer) {
        Preconditions.checkNotNull(eventConsumer);
        this.eventConsumer = eventConsumer;
    }

    @Override
    public void onMessage(MessageExt message) {
        String topic = message.getTopic();
        String value = new String(message.getBody());
        Map<String, String> headers = message.getProperties();
        if (log.isDebugEnabled()) {
            log.debug("received message, topic={}, headers={}, value={}", topic, headers, value);
        }

        //当前消息所在分区的lag. 而不是整个topic
        Long partitionLag = Optional.ofNullable(message.getProperties().get(MessageConst.PROPERTY_MAX_OFFSET))
                .map(e -> Long.parseLong(e) - message.getQueueOffset()).orElse(0L);

        eventConsumer.onEvent(value, EventConsumer.Context.builder()
                .topic(topic)
                .msgId(message.getMsgId())
                .headers(Maps.transformValues(headers, header -> Optional.ofNullable(header).map(String::getBytes).orElse(new byte[]{})))
                .lagSupplier(() -> partitionLag)
                .build());
    }
}
