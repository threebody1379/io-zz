/**
 * 组织架构主数据域：组织（Org）/ 岗位（Post）/ 组织-岗位关联（OrgPost）。
 * <p>
 * 组织已全局统一到本域：iam 已下线 iam_org，账号 / 数据权限 / 业务表 org_id 均使用 md_org.id；
 * 部门主管的账号信息仍由 iam 账号域提供（needLeader 时经 AccountApi 装配）。
 */
package io.zz.mdm.org;
