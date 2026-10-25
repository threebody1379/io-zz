package io.zz.support.redis.lock;

import java.util.function.Supplier;

/**
 * 分布式锁模板：把 Redisson 的「加锁 - 执行 - 释放」收敛成一次调用，
 * 业务侧只需给出「锁场景 + 业务键 + 执行体」，不必自己处理 try / finally 与续期。
 * <p>
 * 用法：
 * <pre>{@code
 * // 抢不到锁抛 OPERATE_TOO_FREQUENTLY；执行体异常 / 返回 null 均正常透传
 * ProcessResult result = distributedLock.execute("pay-order:process", "id:" + id, () -> service.process(req));
 *
 * // 抢不到锁直接跳过，返回 false
 * boolean handled = distributedLock.tryExecute("sync", bizNo, () -> syncService.sync(bizNo));
 * }</pre>
 * <p>
 * 锁 key 由 {@link DistributedLockImpl} 统一拼装为 {@code 服务名:环境:support:lock:场景:业务键}，
 * 与 {@code RateLimiter} 等组件的 key 风格保持一致。
 */
public interface DistributedLock {

    /**
     * 抢锁后执行；抢不到锁抛 {@code ResultCode.OPERATE_TOO_FREQUENTLY}。
     *
     * @param scene  锁场景，通常用「业务名:动作」，如 {@code pay-order:process}
     * @param bizKey 业务键，同一 key 的动作串行执行，如单据 ID / 单号 / 操作人 ID
     */
    <T> T execute(String scene, Object bizKey, Supplier<T> action);

    /**
     * 同 {@link #execute(String, Object, Supplier)}，可自定义等待时间与锁租期。
     */
    <T> T execute(String scene, Object bizKey, LockOptions options, Supplier<T> action);

    /**
     * 无返回值的执行版本。
     */
    void execute(String scene, Object bizKey, Runnable action);

    /**
     * 无返回值 + 自定义锁参数的执行版本。
     */
    void execute(String scene, Object bizKey, LockOptions options, Runnable action);

    /**
     * 抢锁成功才执行；抢不到锁不执行也不抛异常，仅返回 {@code false}（适合「重复提交直接忽略」的场景）。
     *
     * @return 是否抢到锁并执行
     */
    boolean tryExecute(String scene, Object bizKey, Runnable action);

    /**
     * 同 {@link #tryExecute(String, Object, Runnable)}，可自定义等待时间与锁租期。
     */
    boolean tryExecute(String scene, Object bizKey, LockOptions options, Runnable action);
}
