/**
 * 组织架构主数据域：组织（Org）/ 岗位（Post）/ 组织-岗位关联（OrgPost）。
 * <p>
 * 与 uc 的 {@code io.zz.uc.org} 暂时独立：不依赖 uc 的类或表（uc_org / uc_post），
 * 本域自持 md_org / md_post / md_org_post，按 tenant_id 隔离、status 启停。
 * 后续如需与 uc 的组织 / 用户打通，另立映射方案，不在本包直接引用 uc。
 */
package io.zz.mdm.org;
