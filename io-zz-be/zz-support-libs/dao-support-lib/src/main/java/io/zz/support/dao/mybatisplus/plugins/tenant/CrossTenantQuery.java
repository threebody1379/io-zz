package io.zz.support.dao.mybatisplus.plugins.tenant;

import com.baomidou.mybatisplus.core.plugins.IgnoreStrategy;
import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;

import java.util.function.Supplier;

/**
 * 跨租户查询：临时跳过 MyBatis-Plus 的租户行级隔离。
 * <p>
 * 与 {@link IgnoreTenantSelect} 的区别：{@code @IgnoreTenantSelect} 是静态注解、只能标在 Mapper 方法上、
 * 对该方法永久放行；本工具用 MyBatis-Plus 原生的 ThreadLocal 策略（{@link InterceptorIgnoreHelper}）临时放行，
 * 适合「整个调用链都需要跳过租户」的场景（如定时补偿任务先查出有哪些租户、再按租户逐个切换上下文）。
 * 二者由 {@link TenantInterceptor} 同时支持：注解与 ThreadLocal 任一命中即跳过租户过滤。
 * <p>
 * 使用约束：
 * 1. 只用于定位查询（查有实例的租户列表、按引擎实例ID反查租户），**不要在忽略租户的情况下写业务表**——
 *    写入会被填充成 {@code tenant_id = -1} 落到错误租户；
 * 2. 拿到租户ID后必须 {@code DataIsolationContext.init(tenantId)} 再读写业务表；
 * 3. 依赖 ThreadLocal 实现，用完即还原，只允许在独立任务线程使用，不要在 Web 请求线程里嵌套调用。
 */
public final class CrossTenantQuery {

    private CrossTenantQuery() {
    }

    public static <T> T call(Supplier<T> supplier) {
        InterceptorIgnoreHelper.handle(IgnoreStrategy.builder().tenantLine(true).build());
        try {
            return supplier.get();
        } finally {
            InterceptorIgnoreHelper.clearIgnoreStrategy();
        }
    }
}
