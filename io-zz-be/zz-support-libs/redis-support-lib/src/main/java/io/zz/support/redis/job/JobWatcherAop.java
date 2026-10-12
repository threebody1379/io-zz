package io.zz.support.redis.job;


import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TraceUtils;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * {@link JobWatcher} 注解的切面实现：
 * <ol>
 *     <li>{@code distributedLock = true} 时先抢分布式锁，抢不到说明其它实例正在执行，本次直接跳过；</li>
 *     <li>方法声明了 {@link JobContext} 参数时，先取上一次执行的上下文注入该参数；</li>
 *     <li>执行目标方法，捕获异常并把状态置为 {@link JobLogVO.Status#FAIL}；</li>
 *     <li>方法返回 {@link JobResult} 时，把其中的 status / results / context 写入上报的 {@code job_log}；</li>
 *     <li>无论成功失败，执行结束后都通过 {@link JobLogClient} 上报一条任务日志。</li>
 * </ol>
 */
@Aspect
@Slf4j
public class JobWatcherAop {

    /**
     * 分布式锁 key 的业务前缀，最终 key 形如 {@code 服务名:环境:job:任务名}
     */
    private static final String LOCK_KEY_PREFIX = "job";

    private final JobLogClient jobLogClient;
    private final AppRuntime appRuntime;
    private final RedissonClient redissonClient;

    @Builder
    public JobWatcherAop(JobLogClient jobLogClient, AppRuntime appRuntime, RedissonClient redissonClient) {
        this.jobLogClient = jobLogClient;
        this.appRuntime = appRuntime;
        this.redissonClient = redissonClient;
    }

    @Around("@annotation(jobWatcher)")
    public Object around(ProceedingJoinPoint point, JobWatcher jobWatcher) throws Throwable {
        Method method = ((MethodSignature) point.getSignature()).getMethod();
        String name = StringUtils.firstNonBlank(jobWatcher.name(), method.getName());
        String handler = method.getDeclaringClass().getName() + "#" + method.getName();

        // 需要分布式锁时先抢锁；抢不到说明其它实例正在执行，本次直接跳过
        RLock lock = tryLock(jobWatcher, name);
        if (jobWatcher.distributedLock() && lock == null) {
            log.info("任务[{}]未获取到分布式锁, 跳过本次执行, handler = {}", name, handler);
            return null;
        }

        // 只有声明了 JobContext 参数的任务才需要查上一次上下文，避免每次执行都多一次查询
        Object[] args = hasJobContextParameter(method)
                ? bindPreviousContext(point.getArgs(), method, loadPreviousContext(name, handler))
                : point.getArgs();

        String traceId = TraceUtils.getOrCreateTraceId();
        LocalDateTime startTime = LocalDateTime.now();
        JobResult result = JobResult.builder().status(JobLogVO.Status.SUCCESS).build();
        String errorMsg = null;
        try {
            Object proceed = point.proceed(args);
            if (proceed instanceof JobResult jobResult) {
                result = jobResult;
            }
            return proceed;
        } catch (Throwable e) {
            result.setStatus(JobLogVO.Status.FAIL);
            errorMsg = StringUtils.left(StringUtils.firstNonBlank(e.getMessage(), e.getClass().getName()), 1024);
            throw e;
        } finally {
            if (lock != null && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
            report(name, handler, traceId, result, errorMsg, startTime);
        }
    }

    /**
     * 按需加锁：{@code distributedLock = false} 时返回 null 表示无需加锁（调用方据注解判断是否算抢锁失败）。
     */
    private RLock tryLock(JobWatcher jobWatcher, String name) {
        if (!jobWatcher.distributedLock()) {
            return null;
        }
        Zssert.checkNonNull(redissonClient, "Redis不可用, 分布式加锁失败");
        String lockKey = appRuntime == null
                ? LOCK_KEY_PREFIX + ":" + name
                : appRuntime.buildPrefixKey("support", "job", LOCK_KEY_PREFIX, name);
        RLock lock = redissonClient.getLock(lockKey);
        try {
            boolean locked = lock.tryLock(jobWatcher.lockWaitTime(), jobWatcher.lockLeaseTime(), jobWatcher.lockTimeUnit());
            return locked ? lock : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("任务[{}]获取分布式锁被中断, lockKey = {}", name, lockKey, e);
            return null;
        }
    }

    private boolean hasJobContextParameter(Method method) {
        for (Class<?> parameterType : method.getParameterTypes()) {
            if (JobContext.class.isAssignableFrom(parameterType)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取上一次执行的上下文。取不到（首次执行 / 未装配 JobLogClient / 查询失败）时返回空 Map。
     * 返回的是可变副本：任务代码往里写值不会因为不可变 Map 而抛异常。
     */
    private Map<String, Object> loadPreviousContext(String name, String handler) {
        if (jobLogClient == null) {
            return Map.of();
        }
        try {
            return Optional.ofNullable(jobLogClient.getPreviousContext(handler))
                    .map(JobLogClient.GetPreviousContextResp::getContext)
                    .map(HashMap::new)
                    .orElseGet(HashMap::new);
        } catch (Exception e) {
            log.warn("任务[{}]获取上一次执行上下文失败, handler = {}", name, handler, e);
            return new HashMap<>();
        }
    }

    /**
     * 把上一次执行的上下文绑定到方法入参中的 {@link JobContext}（没有实例时新建一个）。
     */
    private Object[] bindPreviousContext(Object[] args, Method method, Map<String, Object> previousContext) {
        Object[] prepared = args == null ? new Object[method.getParameterCount()] : args.clone();
        for (int i = 0; i < method.getParameterCount() && i < prepared.length; i++) {
            if (!JobContext.class.isAssignableFrom(method.getParameterTypes()[i])) {
                continue;
            }
            JobContext jobContext = prepared[i] instanceof JobContext existing ? existing : new JobContext();
            jobContext.setContext(previousContext);
            prepared[i] = jobContext;
        }
        return prepared;
    }

    /**
     * 上报一条任务日志：上报失败只记 warn，绝不影响任务主流程，也不会吞掉业务异常。
     */
    private void report(String name,
                        String handler,
                        String traceId,
                        JobResult result,
                        String errorMsg,
                        LocalDateTime startTime) {
        if (jobLogClient == null) {
            return;
        }
        jobLogClient.report(JobLogVO.builder()
                .traceId(traceId)
                .name(name)
                .handler(handler)
                .status(result.getStatus())
                .context(result.getContext())
                .result(result.getResults())
                .startTime(startTime)
                .endTime(LocalDateTime.now())
                .errorMsg(errorMsg)
                .build());

    }
}
