/**
 * 电商-商品销售层模块。
 * <p>
 * SPU / 分类 / 属性定义与销售属性属于本域；品牌与 SKU 身份来自 MDM 主数据，
 * 本包通过 {@code goods_spu_sku} 把 MDM SKU 绑定到 SPU 并单独维护销售价与履约策略，
 * 不再维护 {@code goods_brand} / {@code goods_sku}。
 */
package io.zz.ecs.goods;
