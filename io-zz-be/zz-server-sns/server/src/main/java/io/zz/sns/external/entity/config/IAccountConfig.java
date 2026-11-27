package io.zz.sns.external.entity.config;

/**
 * 账号类型配置标记接口：每种 {@link io.zz.sns.external.entity.Account.AccountType}
 * 对应的配置类都实现本接口，便于 {@code AccountType#getConfigClass()} 统一引用与按类型反序列化校验。
 */
public interface IAccountConfig {
}
