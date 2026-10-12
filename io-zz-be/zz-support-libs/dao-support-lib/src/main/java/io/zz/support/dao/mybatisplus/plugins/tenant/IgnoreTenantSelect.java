package io.zz.support.dao.mybatisplus.plugins.tenant;

import java.lang.annotation.*;

/**
 * 忽略租户行级隔离.
 *
 * <p>只能标注在 Mapper 方法上: 由 {@link TenantInterceptor} 按 statementId 反射识别, 仅对该 Mapper 方法放行.
 *
 * <p>不支持标注在 Service 方法上(生效范围为整个调用链、粒度太粗且对异步线程无效). 若整个调用链都需要
 * 跳过租户隔离, 请在链路上涉及的每个 Mapper 方法上分别标注; 表本身没有 {@code tenant_id} 列时,
 * {@code TenantHandler#ignoreTable} 会自动跳过, 无需标注本注解.
 */
@Target({ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface IgnoreTenantSelect {
}
