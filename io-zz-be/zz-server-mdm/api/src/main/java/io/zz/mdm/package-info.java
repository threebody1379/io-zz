/**
 * 主数据服务对外契约：{@code @HttpExchange} 接口与接口内请求/返回 DTO。
 *
 * <p>暴露岗位查询契约 {@link io.zz.mdm.org.PostApi}（按岗位编码回显岗位）、
 * 人员契约 {@link io.zz.mdm.person.PersonApi}（iam 账号关联人员、登录取人员及组织岗位）与
 * 组织契约 {@link io.zz.mdm.org.MdmOrgApi}（组织树 / 部门主管）、
 * 品牌契约 {@link io.zz.mdm.material.MdmBrandApi} 与 SKU 契约 {@link io.zz.mdm.material.MdmSkuApi}。</p>
 */
package io.zz.mdm;
