package io.zz.support.event.producer;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * 本地消息发送，避免直接发送到测试环境影响测试。
 * 如果配置了 EventConsumer,会将消息直接传到给 consumer 消费。
 * XXX：只是为了本地测试，不要使用在测试和线上环境
 */
@Slf4j
public class LocalEventProducer extends AbstractEventProducer<LocalEventProducer.LocalMessageMeta> {

    private final EventConsumer eventConsumer;

    private final static ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();

    public LocalEventProducer(EventConsumer eventConsumer,
                              AppRuntime appRuntime,
                              Context<LocalMessageMeta> defaultContext) {
        super(Optional.ofNullable(defaultContext).orElseGet(() -> EventProducer.Context.<LocalMessageMeta>builder().build()), appRuntime);
        this.eventConsumer = eventConsumer;
    }

    @Override
    public BiConsumer<Event, Context<LocalMessageMeta>> getSender() {
        return (event, context) -> {
            if (eventConsumer == null) {
                log.info("====IGNORE even since having no event consumer！{}", event);
                return;
            }

            Map<String, byte[]> consumerHeaders = Optional.ofNullable(context.getHeaders()).orElse(Map.of()).entrySet().stream()
                    .map(e -> Pair.of(e.getKey(), e.getValue().getBytes(StandardCharsets.UTF_8)))
                    .collect(Collectors.toMap(Pair::getKey, Pair::getValue));

            Runnable sender = () -> {
                EventConsumer.Context consumerContext = EventConsumer.Context.builder()
                        .topic(context.getEventCode().getServerName())
                        .msgId(event.getId())
                        .eventCode(context.getEventCode())
                        .headers(consumerHeaders)
                        .build();
                eventConsumer.onEvent(event.toJsonString(), consumerContext);
            };
            //提交到executor, 并延迟50ms. 模拟线上produce 到 sender的时间
            executor.schedule(sender, 50, TimeUnit.MILLISECONDS);
        };
    }

    @NoArgsConstructor
    @Getter
    @ToString
    public static class LocalMessageMeta {
    }
}
