package io.zz.mdm.store.domain.config;

/**
 * 店铺类型化参数契约：结构由 {@code Store.StoreType.configClass} 决定，
 * 落库前统一调用 {@link #check()} 校验，参数 JSON 放主表 config 列。
 */
public interface IStoreConfig {

    void check();
}
