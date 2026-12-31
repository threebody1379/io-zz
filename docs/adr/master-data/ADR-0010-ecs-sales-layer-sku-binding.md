# ADR-0010 ECS 商品改为销售层：SPU 绑定 MDM SKU 并独立维护销售价

- 状态：已接受
- 日期：2026-11-25
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0008` 建立品牌 / SKU 主数据；本决策取代其「不修改 / 不迁移 / 不复用 ECS goods_sku」与「集成前另开映射 ADR」两条边界

## 背景

1. `ADR-0008` 落地后，MDM 已有 `md_brand` / `md_sku` / `md_sku_attr_value` 及前端主档页面，但 ECS 仍保留同构的 `goods_brand` / `goods_sku` 全量维护，形成两套并行 SKU / 品牌真源。
2. 购物车、下单、订单快照、售后换货都直接引用 `goods_sku.id`；MDM SKU 表达的是物料下的库存身份，缺少 SPU 归属、销售价、销售属性组合与权益交付语义，不能整体替代销售 SKU。
3. WMS 已按 `md_sku.id` 作为库存身份，跨系统必须统一 SKU 编码空间；需要确定 ECS 销售层如何消费 MDM 身份，同时保留电商侧价格 / 履约策略。

## 决策

1. ECS 商品域只保留销售层：SPU、本地分类、属性定义、销售属性取值与附件；品牌与 SKU 身份来自 MDM。删除 ECS 的 `goods_brand` / `goods_sku` 表、实体、维护接口与前端维护页面。
2. 新增 `goods_spu_sku` 映射表：一行 = 一个 SPU 绑定的一个 MDM SKU（`md_sku_id` 指向 `md_sku.id`）。`md_sku_code/name/spec/image` 是绑定时从 MDM 冗余的快照，主数据变更不自动回写；同一 MDM SKU 可绑定到多个 SPU。
3. 销售价 `price` / 市场价 `market_price` / 商品类型 / 履约方式 / 权益交付编码 / 销售属性（`goods_attr_ref`，`ref_type = SPU_SKU`）/ 附件随绑定行维护，不由 MDM 覆盖。新增时商品类型按 MDM 物料类型推导（`VIRTUAL → BENEFIT`，其它 → `PHYSICAL`），MDM 的 `price` 只作为前端选 SKU 时的参考。
4. 写入与读取都收敛到 SPU：`POST /goods/spu/upsert` 的 `skus` 数组全量覆盖，`POST /goods/spu/detail` 的 `needSku=true` 返回绑定列表；不单独提供 `SpuSkuController` / `/goods/spu-sku/**`，`SpuSkuService` 仅作为购物车与订单域的内部查询服务。品牌 / SKU 通过 `zz-mdm-api` 的 `MdmBrandApi` / `MdmSkuApi` 查询并校验启用状态。
5. 购物车与订单的 `skuId` 改为 `goods_spu_sku.id`；订单行快照的 `sku_code` / `product_name` 取绑定行上的 MDM 快照字段。`md_sku.id` 不直接暴露给交易链路。
6. ECS 分类与属性定义暂留本地：MDM 分类 / 属性没有 SPU 层级与 `scopes` / 销售属性维度语义，不在本次范围内迁移。

## 后果

- 品牌与 SKU 身份只有 MDM 一个真源；ECS 只持有销售语义，MDM SKU 停用后新绑定被拒绝，但历史订单快照不受影响。
- `goods_spu_sku.id` 成为交易侧唯一销售 SKU ID；存量 `goods_sku.id` 需按「SPU + MDM SKU 编码」人工核对建立映射后，才能迁移购物车 / 订单 / `goods_attr_ref` / `goods_attachment`，不可直接按编码等同身份。
- `ADR-0008` 中品牌继承、SKU 静态履约能力等主数据规则继续有效；仅两域边界按本决策调整。
- 销售层与主数据解耦的代价：MDM SKU 的编码 / 名称变更不会立即反映在 ECS 展示，需后续按需做刷新或事件同步。
