package io.zz.support.event.consumer;

import com.google.common.base.Stopwatch;
import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.ListMultimap;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.event.Event;
import io.zz.support.event.EventHandler;
import io.zz.support.event.EventHandlerContext;
import io.zz.support.event.IEventCode;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * 批量处理事件处理器。
 * 按照 handler 维度来路由感兴趣的 events
 */
@Slf4j
public class BatchEventConsumer implements EventConsumer {
    final protected ListMultimap<EventHandler, IEventCode> handlers = ArrayListMultimap.create();
    private final boolean logEnabled;
    private BiConsumer<Exception, String> exceptionHandler;

    public BatchEventConsumer(BiConsumer<Exception, String> exceptionHandler, boolean logEnabled) {
        this.exceptionHandler = exceptionHandler;
        this.logEnabled = logEnabled;
    }

    @Override
    public Boolean registerHandler(EventHandlerContext context) {
        handlers.put(context.getEventHandler(), context.getEventCode());
        return null;
    }

    @Override
    public Boolean registerHandlers(List<IEventCode> list, EventHandler eventHandler, String name) {
        handlers.putAll(eventHandler, list);
        return true;
    }

    @Override
    public boolean onEvent(String s, Context context) {
        throw new UnsupportedOperationException();
    }

    public boolean onEvents(List<BatchEvent> batchEvents) {
        // 默认开启日志，如需关闭日志，在调用onEvent的时候，设置logEnable为false
        if (batchEvents.isEmpty()) {
            return false;
        }
        log.info("====MQ CONSUMER BATCH2==== events={}", logEnabled ? JsonUtil.toPrettyJsonString(batchEvents) : batchEvents.size());
        List<Event> events = batchEvents.stream().map(EventConsumer.BatchEvent::toEvent).toList();
        Stopwatch stopwatch = Stopwatch.createUnstarted();
        handlers.asMap().forEach((handler, codes) -> {
            try {
                stopwatch.start();
                ImmutableSet<IEventCode> handleCodes = ImmutableSet.copyOf(codes);
                // 过滤感兴趣的数据给 handler
                List<Event> filteredEvents = events.stream().filter(e -> handleCodes.contains(e.getEventCode())).collect(Collectors.toList());
                if (filteredEvents.isEmpty()) {
                    return;
                }

                handler.onEvents(filteredEvents, null);

                String clazzName = handler.getClass().getCanonicalName();
                long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
                log.info("====MQ CONSUMER BATCH2====, handledSize={}, handled by {}, cost {} millis", filteredEvents.size(), clazzName, elapsed);

                if (elapsed > TimeUnit.MINUTES.toMillis(1)) {
                    String msg = String.format("take too long %d millis for %s to handle %s",
                            elapsed, clazzName, filteredEvents);
                    handleException(new BusinessException(ResultCode.PROCESS_TIMEOUT), msg);
                }
            } catch (BusinessException ex) {
                String payloads = JsonUtil.toPrettyJsonString(batchEvents);
                log.warn("====MQ CONSUMER BATCH====, handler={}, handle event warning, event = {}", handler.getClass().getCanonicalName(),
                        payloads, ex);
                handleException(ex, payloads);
            } catch (Exception ex) {
                String payloads = JsonUtil.toJsonString(batchEvents);
                log.error("====MQ CONSUMER BATCH====, handler={}, handle event error, event = {}", handler.getClass().getCanonicalName(),
                        payloads, ex);
                handleException(ex, payloads);
            } finally {
                // stopwatch必须reset()，否则下一次stopwatch.start()会报错
                stopwatch.reset();
            }
        });
        return true;
    }

    private void handleException(Exception ex, String msg) {
        if (exceptionHandler != null) {
            exceptionHandler.accept(ex, msg);
        }
    }
}
