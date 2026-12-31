package io.zz.sns.im.processor;

/**
 * IM 操作处理器：每个 Service 的公开操作对应一个实现，由注册中心按 Action 分发。
 *
 * @param <A> 操作枚举
 */
public interface ImProcessor<A extends Enum<A>> {

    /** 本实现承担的操作，注册中心据此建路由 */
    A action();

    /** 处理请求；args 按各 Service 方法签名顺序传入 */
    Object process(Object... args);
}
