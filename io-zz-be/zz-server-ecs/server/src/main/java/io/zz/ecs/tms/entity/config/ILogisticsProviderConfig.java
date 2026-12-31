package io.zz.ecs.tms.entity.config;

/**
 * 承运商接入参数标记接口：{@code LogisticsSupplier.Type#getConfigClass()} 统一指向本接口的实现，
 * 用于把 {@code tms_supplier.ext} JSON 按类型反序列化并校验。
 */
public interface ILogisticsProviderConfig {

    /**
     * 校验参数合法性，校验失败抛 Zssert 异常。
     */
    void check();
}
