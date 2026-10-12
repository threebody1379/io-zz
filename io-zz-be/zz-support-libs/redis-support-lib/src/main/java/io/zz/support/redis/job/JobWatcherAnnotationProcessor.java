package io.zz.support.redis.job;


import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeansException;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.annotation.Schedules;
import org.springframework.util.ReflectionUtils;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.concurrent.TimeUnit;

/**
 * 让 {@link JobWatcher} 注解生效：把 cron / fixedRate / fixedDelay 转成 {@link Scheduled} 交给父类调度。
 *
 * <p>父类 {@code ScheduledAnnotationBeanPostProcessor} 只允许无参方法（{@code createRunnable} 里硬校验
 * {@code parameterCount == 0}）。{@link JobWatcher} 支持任务方法声明 {@link JobContext} 参数，因此这里重写
 * {@link #createRunnable(Object, Method, String)}：带参方法用「按参数个数补 null 后调用」的 Runnable，
 * 实际的 {@link JobContext} 注入交给 {@link JobWatcherAop} 在 {@code @Around} 中完成；无参方法仍走父类逻辑。
 */
public class JobWatcherAnnotationProcessor extends ScheduledAnnotationBeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        super.postProcessAfterInitialization(bean, beanName);

        Class<?> clazz = bean.getClass();
        // 遍历所有方法
        for (Method method : clazz.getDeclaredMethods()) {
            JobWatcher jobWatcher = AnnotationUtils.findAnnotation(method, JobWatcher.class);
            if (jobWatcher == null) {
                continue;
            }
            Scheduled scheduled = new Scheduled() {
                @Override
                public Class<? extends Annotation> annotationType() {
                    return Schedules.class;
                }

                @Override
                public String cron() {
                    return jobWatcher.cron();
                }

                @Override
                public String zone() {
                    return jobWatcher.zone();
                }

                @Override
                public long fixedRate() {
                    return jobWatcher.fixedRate();
                }

                @Override
                public String fixedRateString() {
                    return jobWatcher.fixedRateString();
                }

                @Override
                public long fixedDelay() {
                    return jobWatcher.fixedDelay();
                }

                @Override
                public String fixedDelayString() {
                    return jobWatcher.fixedDelayString();
                }

                @Override
                public long initialDelay() {
                    return jobWatcher.initialDelay();
                }

                @Override
                public String initialDelayString() {
                    return jobWatcher.initialDelayString();
                }

                @Override
                public TimeUnit timeUnit() {
                    return jobWatcher.timeUnit();
                }

                @Override
                public String scheduler() {
                    return jobWatcher.scheduler();
                }
            };
            processScheduled(scheduled, method, bean);
        }
        return bean;
    }

    @Override
    protected Runnable createRunnable(Object target, Method method, String qualifier) {
        // 无参方法：沿用父类（ScheduledMethodRunnable，含 scheduler qualifier / 观测注册等完整行为）
        if (method.getParameterCount() == 0) {
            return super.createRunnable(target, method, qualifier);
        }
        // 带参方法（如声明 JobContext）：调度时按参数个数补 null 入参调用，由 JobWatcherAop 在
        // @Around 中把上一次执行上下文填入 JobContext 参数，避免触发父类"Only no-arg"校验。
        Method invocableMethod = AopUtils.selectInvocableMethod(method, target.getClass());
        return () -> {
            Object[] args = new Object[method.getParameterCount()];
            try {
                ReflectionUtils.makeAccessible(invocableMethod);
                invocableMethod.invoke(target, args);
            } catch (InvocationTargetException ex) {
                throw new UndeclaredThrowableException(ex.getTargetException());
            } catch (IllegalAccessException ex) {
                throw new UndeclaredThrowableException(ex);
            }
        };
    }
}