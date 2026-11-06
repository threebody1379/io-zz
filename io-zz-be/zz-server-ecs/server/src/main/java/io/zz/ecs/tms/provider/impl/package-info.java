/**
 * 承运商适配器实现：实现类由 {@code LogisticsSupplier.Type#getProviderClass()} 指定，
 * 由 {@code LogisticsProviderRegistry} 按 class 从 Spring 容器获取。
 * <p>
 * 新增承运商：建子包 → 加 {@code @Component} 实现类 + {@code entity/config} 下参数类 →
 * 在类型枚举补 configClass / providerClass，无需改动路由与表结构。
 * <p>
 * {@code impl/mock} 是仅本地联调装配的模拟承运商（{@code tms.mock-provider.enabled=true}）：
 * 内存模拟发货取号与状态推进，不请求外部网关，用于验证状态同步 job 的回填闭环。
 */
package io.zz.ecs.tms.provider.impl;
