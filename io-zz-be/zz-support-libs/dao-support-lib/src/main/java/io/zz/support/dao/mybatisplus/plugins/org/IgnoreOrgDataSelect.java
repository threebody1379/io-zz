package io.zz.support.dao.mybatisplus.plugins.org;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 忽略组织数据隔离({@code org_id} 行级过滤), 用法与 {@code IgnoreTenantSelect} 一致.
 *
 * <ul>
 *   <li>只能标注在 Mapper 方法上: 由 {@link OrgDataIsolationInterceptor} 直接识别, 该方法的所有 SQL 跳过隔离;</li>
 *   <li>不支持标注在 Service 方法上(生效范围为整个调用链、粒度太粗且对异步线程无效), 需按 Mapper 方法分别标注;</li>
 *   <li>仅影响 org_id 数据权限, 租户隔离不受影响(需要一并忽略请同时标注 {@code IgnoreTenantSelect}).</li>
 * </ul>
 *
 * <p>注意: 跳过组织隔离意味着 SQL 不做 org_id 限制, 适用于全局数据(如组织树、字典)等明确
 * 不属于业务数据范围的查询, 请确认无越权风险后再使用.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface IgnoreOrgDataSelect {
}
