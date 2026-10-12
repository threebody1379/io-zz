package io.zz.support.event.producer;

import com.google.common.collect.Maps;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.utils.TraceUtils;
import io.zz.support.event.Event;
import io.zz.support.event.EventCode;
import io.zz.support.event.EventHeaders;
import io.zz.support.event.IEventCode;
import io.zz.support.event.tx.TransactionUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.io.Serializable;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * 默认EventProducer，抽象里事件的组装和事务后发送的逻辑，提供一个Sender，具体服务具体提供
 */
@Slf4j
public abstract class AbstractEventProducer<Meta> implements EventProducer<Meta> {

    /**
     * @return 返回发送消息的发送器
     */
    public abstract BiConsumer<Event, Context<Meta>> getSender();

    protected Context<Meta> defaultContext;

    protected AppRuntime appRuntime;

    public AbstractEventProducer(Context<Meta> defaultContext, AppRuntime appRuntime) {
        this.defaultContext = defaultContext;
        this.appRuntime = appRuntime;
    }

    @Override
    public void send(IEventCode iEventCode, Serializable data, Context<Meta> context) {
        EventCode eventCode = EventCode.builder()
                .serverName(StringUtils.firstNonBlank(iEventCode.getServerName(), appRuntime.getServername()))
                .eventName(iEventCode.getEventName())
                .version(iEventCode.getVersion())
                .build();
        Context<Meta> copiedContext = buildContext(eventCode, context, Map.of());
        Event event = Event.builder()
                .eventCode(eventCode.getEventCodeName())
                .data(data)
                .build();

        Runnable runnable = () -> {
            try {
                getSender().accept(event, copiedContext);
            } catch (Exception e) {
                log.error("==MQ PRODUCER error {} {} ==, context={}, message = {}", eventCode, copiedContext.getTraceId(),
                        copiedContext, event, e);
                throw e;
            }
        };
        doRun(runnable, copiedContext);
    }

    @Override
    public void send(IEventCode eventCode, Serializable data) {
        send(eventCode, data, defaultContext);
    }


    private void doRun(Runnable runnable, Context<Meta> context) {
        if (context.isTransactional()) {
            runnable.run();
        } else {
            TransactionUtils.afterCommit(runnable);
        }
    }

    private Context<Meta> buildContext(EventCode eventCode,
                                       Context<Meta> context,
                                       Map<String, String> extraHeader) {
        Map<String, String> copiedHeaders = Maps.newHashMap(Optional.ofNullable(context.getHeaders())
                .orElse(Objects.requireNonNullElse(extraHeader, Map.of())));
        String traceId = TraceUtils.getOrCreateTraceId();
        copiedHeaders.put(EventHeaders.TRACE_ID, traceId);
        copiedHeaders.put(EventHeaders.EVENT_CODE, eventCode.getEventCodeName());
        DataIsolationContext.getTenantOpt().ifPresent(p -> {
            copiedHeaders.put(EventHeaders.TENANT_ID, p.getTenantId() + "");
        });

        return context.toBuilder().traceId(traceId).headers(copiedHeaders).eventCode(eventCode).build();
    }

}
