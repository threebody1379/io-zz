package io.zz.flow.instance.runtime;

import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 {@link FlowableInstanceEventListener} 注册进 Flowable 引擎。
 * <p>
 * 用 {@link EngineConfigurationConfigurer} 而不是等 starter 自动收集：配置器在
 * {@code buildProcessEngine} 之前执行（引擎 init 时才构建 EventDispatcher），
 * 加到 {@code eventListeners} 才能保证所有事件都派发到该监听器；
 * 即使 starter 也自动注册了同一实例，事件登记是按 processInstanceId 去重的 {@code Set}，不会重复同步。
 */
@Configuration
public class FlowableEventListenerConfig {

    @Bean
    public EngineConfigurationConfigurer<SpringProcessEngineConfiguration> flowInstanceEventListenerConfigurer(
            FlowableInstanceEventListener listener) {
        return configuration -> {
            // 复制现有监听器再回填，避免覆盖其它配置器已注册的监听器（不同版本 getEventListeners 可能为 null）
            List<FlowableEventListener> listeners = configuration.getEventListeners();
            List<FlowableEventListener> merged = listeners == null
                    ? new ArrayList<>()
                    : new ArrayList<>(listeners);
            merged.add(listener);
            configuration.setEventListeners(merged);
        };
    }

    /**
     * 事件发布专用调度线程（{@link FlowableInstanceEventListener#flush()} 与指标周期日志）：与默认单线程
     * {@code TaskScheduler}（{@code @JobWatcher} 任务在用）隔离，避免低频全量扫描把 1s 的发布堵住。
     */
    @Bean(name = "flowRuntimeScheduler")
    public TaskScheduler flowRuntimeScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("flow-runtime-sync-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        // 不手动 initialize：ThreadPoolTaskScheduler 实现 InitializingBean，Spring 会在 Bean 创建后自动调用
        return scheduler;
    }
}
