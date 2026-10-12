package io.zz.support.event.consumer;


import com.google.common.base.Preconditions;
import com.google.common.base.Stopwatch;
import com.google.common.base.Strings;
import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ListMultimap;
import com.google.common.collect.Maps;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.event.*;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.CollectionUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 事件处理器仓库
 * 可以在多个地方使用.
 */
@Slf4j
public class EventHandlerRepository {
    protected final ListMultimap<EventCode, EventHandlerContext> handlers = ArrayListMultimap.create();
    private AntPathMatcher antPathMatcher;

    /**
     * 只elapse 超过多少毫秒才进行日志记录。默认 3ms
     */
    private final Long logElapsedThreshold;
    private final Long maxAllowElapsedMillis;
    private final Boolean logEnabled;
    private final Predicate<Event> logFilter;
    private final AppRuntime appRuntime;

    private final Consumer<EventHandledWrapper> globalExceptionHandler;


    @Builder
    public EventHandlerRepository(boolean supportPattern,
                                  AppRuntime appRuntime,
                                  Boolean logEnabled,
                                  Predicate<Event> logFilter,
                                  Long logElapsedThreshold,
                                  Long maxAllowElapsedMillis,
                                  Consumer<EventHandledWrapper> globalExceptionHandler) {
        this.appRuntime = appRuntime;
        this.logEnabled = Optional.ofNullable(logEnabled).orElse(Boolean.TRUE);
        this.logFilter = logFilter;
        this.logElapsedThreshold = Optional.ofNullable(logElapsedThreshold).orElse(3L);
        this.maxAllowElapsedMillis = Optional.ofNullable(maxAllowElapsedMillis).orElse(10_000L);
        this.globalExceptionHandler = Optional.ofNullable(globalExceptionHandler).orElse(EventHandledWrapper::doPrintException);
        if (supportPattern) {
            antPathMatcher = new AntPathMatcher(IEventCode.SPLITTER);
            antPathMatcher.setCachePatterns(true);
        }
    }

    public Boolean registerHandler(EventHandlerContext handlerHolder) {
        handlerHolder.check();

        //如果传入了key则检查部重复
        if (StringUtils.isNoneBlank(handlerHolder.getHandlerKey())) {
            Set<String> existsHandlerKeys = handlers.values().stream()
                    .map(EventHandlerContext::getHandlerKey)
                    .filter(StringUtils::isNoneBlank)
                    .collect(Collectors.toSet());
            Preconditions.checkArgument(!existsHandlerKeys.contains(handlerHolder.getHandlerKey()));
        }

        EventCode eventCode = EventCode.of(handlerHolder.getEventCode());
        if (StringUtils.isBlank(eventCode.getServerName())) {
            eventCode.setServerName(appRuntime.getServername());
        }
        handlers.put(eventCode, handlerHolder);
        return true;
    }

    public boolean canHandle(IEventCode eventCode) {
        if (!isSupportPattern()) {
            return handlers.containsKey(EventCode.of(eventCode));
        }

        return handlers.keySet().stream()
                .anyMatch(key -> antPathMatcher.match(key.toString(), EventCode.of(eventCode).toString()));
    }

    /**
     * 处理事件
     *
     * @param event 事件
     * @return 如果有注册的handler处理事件返回true, 否则false
     */
    public boolean process(Event event, EventConsumer.Context context) {
        initContext(context);
        try {
            return doProcess(event, context);
        } catch (Exception ex) {
            throw ex;
        } finally {
            restContext();
        }
    }

    private boolean doProcess(Event event, EventConsumer.Context context) {
        Stopwatch stopwatch = Stopwatch.createUnstarted();
        EventCode eventCode = context.getEventCode();

        Map<String, Long> handleCosts = Maps.newHashMap();

        String eventLogText = event.toJsonString();

        List<EventHandlerContext> eventHandlers = getEventHandlers(eventCode, context);
        eventHandlers.forEach(handler -> {
            try {
                stopwatch.start();
                handler.getEventHandler().onEvent(event, context);

                long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
                // 为了避免太多日志输出，只有处理时间超过
                if (elapsed > logElapsedThreshold) {
                    handleCosts.put(handler.getName(), elapsed);
                }

                if (elapsed > maxAllowElapsedMillis) {
                    String msg = String.format("[%s] take too long %d millis for %s to handle event=%s",
                            context.getTraceId(), elapsed, handler.getName(), eventLogText);
                    log.warn(msg);
                }
            } catch (Exception ex) {
                handleException(event, context, handler, ex);
            } finally {
                // stopwatch必须reset()，否则下一次stopwatch.start()会报错
                stopwatch.reset();
            }
        });
        if (getLogEnabled(event, context)) {
            log.info("==MQ CONSUMER {}==, timeCosts = {} {}",
                    context.getSummary(), JsonUtil.toJsonString(handleCosts), eventLogText);
        }
        return !eventHandlers.isEmpty();
    }

    public boolean batchProcess(List<Event> events, EventConsumer.Context context) {
        initContext(context);
        try {
            return doPatchProcess(events, context);
        } catch (Exception ex) {
            throw ex;
        } finally {
            restContext();
        }
    }

    /**
     * 批量处理多条事件
     *
     * @param events
     * @param context
     * @return
     */
    private boolean doPatchProcess(List<Event> events, EventConsumer.Context context) {
        Stopwatch stopwatch = Stopwatch.createUnstarted();
        List<EventHandlerContext> eventHandlers = getEventHandlers(context.getEventCode(), context);
        eventHandlers.forEach(handler -> {
            try {
                stopwatch.start();
                String clazzName = handler.getClass().getCanonicalName();
                log.info("====MQ CONSUMER BATCH====, start handling by {}", clazzName);
                handler.getEventHandler().onEvents(events, context);

                long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
                log.info("====MQ CONSUMER BATCH====, handled by {}, cost {} millis", clazzName, elapsed);

                if (elapsed > maxAllowElapsedMillis) {
                    String msg = String.format("take too long %d millis for %s to handle %s",
                            elapsed, clazzName, events);
                    log.warn(msg);
                }
            } catch (BusinessException ex) {
                String payloads = JsonUtil.toPrettyJsonString(events);
                log.warn("====MQ CONSUMER BATCH====, handle event warning, event = {}", payloads, ex);
            } catch (Exception ex) {
                String payloads = JsonUtil.toPrettyJsonString(events);
                log.error("====MQ CONSUMER BATCH====, handle event error, event = {}", payloads, ex);
            } finally {
                // stopwatch必须reset()，否则下一次stopwatch.start()会报错
                stopwatch.reset();
            }
        });
        return !eventHandlers.isEmpty();
    }

    public boolean isHandled(Event event) {
        Preconditions.checkArgument(event != null);
        Preconditions.checkArgument(event.getEventCode() != null);

        return canHandle(EventCode.of(event.getEventCode()));
    }

    private void handleException(Event event,
                                 EventConsumer.Context consumerContext,
                                 EventHandlerContext context,
                                 Exception exception) {
        EventHandledWrapper wrapper = EventHandledWrapper.builder()
                .event(event)
                .consumeContext(consumerContext)
                .name(context.getName())
                .handlerKey(context.getHandlerKey())
                .exception(exception)
                .build();
        if (globalExceptionHandler != null) {
            globalExceptionHandler.accept(wrapper);
        }
        if (context.getExceptionHandler() != null) {
            context.getExceptionHandler().accept(wrapper);
        }
    }

    private List<EventHandlerContext> getEventHandlers(IEventCode eventCode, EventConsumer.Context context) {
        List<EventHandlerContext> eventHandlerHolders;
        if (!isSupportPattern()) {
            eventHandlerHolders = handlers.get(EventCode.of(eventCode));
        } else {
            eventHandlerHolders = handlers.keySet().stream()
                    .filter(key -> antPathMatcher.match(key.toString(), eventCode.toString()))
                    .flatMap(key -> handlers.get(key).stream())
                    .collect(Collectors.toList());
        }
        return eventHandlerHolders.stream()
                .filter(p -> {
                    if (CollectionUtils.isEmpty(context.getTriggerHandlerKeys()) || Strings.isNullOrEmpty(p.getHandlerKey())) {
                        return true;
                    }
                    return context.getTriggerHandlerKeys().contains(p.getHandlerKey());
                })
                .collect(Collectors.toList());
    }

    public boolean getLogEnabled(Event event, EventConsumer.Context context) {
        // consumer显式声明了日志开关，则直接使用
        if (logEnabled != null) {
            return logEnabled && (logFilter == null || logFilter.test(event));
        }
        return logFilter == null || logFilter.test(event);
    }

    private boolean isSupportPattern() {
        return antPathMatcher != null;
    }


    public void initContext(EventConsumer.Context context) {
        if (!context.getHeaders().containsKey(EventHeaders.TENANT_ID)) {
            return;
        }
        byte[] bytes = context.getHeaders().get(EventHeaders.TENANT_ID);
        DataIsolationContext.initIfAbsent(Long.parseLong(new String(bytes, StandardCharsets.UTF_8)));

    }

    public void restContext() {
        DataIsolationContext.clear();
    }
}
