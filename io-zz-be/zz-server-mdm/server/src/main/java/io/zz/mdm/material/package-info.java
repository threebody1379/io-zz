/**
 * 物料主数据域：物料（条码内嵌为 JSON）/ 品牌 / SKU / 分类 / 单位 / 附件 / 扩展属性 / 单位换算 / 分类-属性绑定。
 * 品牌为物料与 SKU 共用主档；SKU 一对多归属物料。
 * 主档以 tenant_id 隔离、status 启停；子表靠父表 ID 隔离，可物理删除。
 */
package io.zz.mdm.material;
