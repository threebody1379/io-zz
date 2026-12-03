package io.zz.infra.mcs.sse;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 公告 SSE 推送通道。
 * <p>
 * 只广播「公告已变更」信号，不推送用户私有数据；客户端收到后按自身权限重新调用
 * {@code /announce/list} 拉取未读列表，避免 SSE 连接承载用户维度的数据过滤逻辑。
 */
@Slf4j
@Component
public class AnnounceSseNotifier {

    private static final long TIMEOUT_MS = 30L * 60 * 1000;
    private static final long HEARTBEAT_SECONDS = 25;

    private final Set<SseEmitter> emitters = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "announce-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    @PostConstruct
    public void init() {
        heartbeatExecutor.scheduleAtFixedRate(
                this::sendHeartbeat, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void destroy() {
        heartbeatExecutor.shutdownNow();
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        send(emitter, SseEmitter.event().name("ready").data("ok"));
        return emitter;
    }

    public void notifyChanged() {
        SseEmitter.SseEventBuilder event = SseEmitter.event()
                .name("announce-changed")
                .data("changed");
        emitters.forEach(emitter -> send(emitter, event));
    }

    private void sendHeartbeat() {
        SseEmitter.SseEventBuilder ping = SseEmitter.event().comment("ping");
        emitters.forEach(emitter -> send(emitter, ping));
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            emitters.remove(emitter);
            log.debug("announce sse emitter removed: {}", e.getMessage());
        }
    }
}
