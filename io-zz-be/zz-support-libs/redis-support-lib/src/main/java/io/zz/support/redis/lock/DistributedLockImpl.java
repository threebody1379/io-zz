package io.zz.support.redis.lock;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 基于 Redisson {@link RLock} 的分布式锁模板实现。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>不指定租期时使用看门狗续期，业务执行多久锁就持有多久，进程退出后自动释放；</li>
 *     <li>释放前校验 {@code isHeldByCurrentThread()}，避免误释放他人（或已过期后他人重新获取）的锁，释放失败只记日志不影响业务结果；</li>
 *     <li>等待被中断时复位线程中断标记，并以业务异常上抛。</li>
 * </ul>
 */
@Slf4j
public class DistributedLockImpl implements DistributedLock {

    /**
     * 锁 key 的业务前缀，最终 key 形如 {@code 服务名:环境:support:lock:场景:业务键}
     */
    private static final String LOCK_CATEGORY = "support:lock";

    private final RedissonClient redissonClient;
    private final AppRuntime appRuntime;

    @Builder
    public DistributedLockImpl(RedissonClient redissonClient, AppRuntime appRuntime) {
        this.redissonClient = redissonClient;
        this.appRuntime = appRuntime;
    }

    @Override
    public <T> T execute(String scene, Object bizKey, Supplier<T> action) {
        return execute(scene, bizKey, LockOptions.DEFAULT, action);
    }

    @Override
    public <T> T execute(String scene, Object bizKey, LockOptions options, Supplier<T> action) {
        Zssert.checkNonNull(action, "锁内执行体不能为空");
        String lockKey = buildKey(scene, bizKey);
        RLock lock = acquire(lockKey, options);
        if (lock == null) {
            throw ResultCode.OPERATE_TOO_FREQUENTLY.toException("操作正在处理中，请稍后重试");
        }
        try {
            return action.get();
        } finally {
            release(lock, lockKey);
        }
    }

    @Override
    public void execute(String scene, Object bizKey, Runnable action) {
        execute(scene, bizKey, LockOptions.DEFAULT, action);
    }

    @Override
    public void execute(String scene, Object bizKey, LockOptions options, Runnable action) {
        Zssert.checkNonNull(action, "锁内执行体不能为空");
        execute(scene, bizKey, options, () -> {
            action.run();
            return null;
        });
    }

    @Override
    public boolean tryExecute(String scene, Object bizKey, Runnable action) {
        return tryExecute(scene, bizKey, LockOptions.DEFAULT, action);
    }

    @Override
    public boolean tryExecute(String scene, Object bizKey, LockOptions options, Runnable action) {
        Zssert.checkNonNull(action, "锁内执行体不能为空");
        String lockKey = buildKey(scene, bizKey);
        RLock lock = acquire(lockKey, options);
        if (lock == null) {
            log.info("未获取到分布式锁, 跳过本次执行, lockKey = {}", lockKey);
            return false;
        }
        try {
            action.run();
            return true;
        } finally {
            release(lock, lockKey);
        }
    }

    /**
     * 抢锁：抢到返回锁对象，抢不到返回 {@code null}。
     */
    private RLock acquire(String lockKey, LockOptions options) {
        LockOptions opts = options == null ? LockOptions.DEFAULT : options;
        Duration waitTime = opts.getWaitTime() == null ? Duration.ZERO : opts.getWaitTime();
        Duration leaseTime = opts.getLeaseTime();
        boolean useWatchdog = leaseTime == null || leaseTime.isZero() || leaseTime.isNegative();

        RLock lock = redissonClient.getLock(lockKey);
        try {
            boolean locked = useWatchdog
                    // 不传租期时 Redisson 走看门狗续期，业务耗时长也不会被提前释放
                    ? lock.tryLock(waitTime.toMillis(), TimeUnit.MILLISECONDS)
                    : lock.tryLock(waitTime.toMillis(), leaseTime.toMillis(), TimeUnit.MILLISECONDS);
            return locked ? lock : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("获取分布式锁被中断, lockKey = {}", lockKey, e);
            throw ResultCode.RUNTIME_EXCEPTION.toException("获取分布式锁被中断，请稍后重试");
        }
    }

    private void release(RLock lock, String lockKey) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (Exception e) {
            log.error("释放分布式锁失败, lockKey = {}", lockKey, e);
        }
    }

    private String buildKey(String scene, Object bizKey) {
        Zssert.checkStringNotEmpty(scene, "锁场景不能为空");
        Zssert.checkNonNull(bizKey, "锁业务键不能为空");
        return appRuntime != null
                ? appRuntime.buildPrefixKey(LOCK_CATEGORY, scene, bizKey)
                : LOCK_CATEGORY + ":" + scene + ":" + Objects.toString(bizKey);
    }
}
