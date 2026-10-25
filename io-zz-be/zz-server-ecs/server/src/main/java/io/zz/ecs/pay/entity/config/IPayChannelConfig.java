package io.zz.ecs.pay.entity.config;

import io.zz.support.common.exception.Zssert;

/**
 * 支付渠道参数标记接口：每种 {@link io.zz.ecs.pay.entity.PayChannel.Type}
 * 对应的参数类都实现本接口，便于 {@code Type#getConfigClass()} 统一引用与按类型反序列化校验。
 * <p>
 * 各实现类通过 {@link #check()} 收敛自身的参数校验逻辑（必填项、密钥格式等），
 * 由 {@code PayChannelServiceImpl#checkConfig} 在落库前统一调用，避免校验散落在业务代码。
 */
public interface IPayChannelConfig {

    /**
     * 校验参数合法性，校验失败抛出 {@link Zssert} 异常。
     */
    void check();
}
