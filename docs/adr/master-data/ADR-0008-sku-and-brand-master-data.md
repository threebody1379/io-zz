# ADR-0008 品牌与 SKU 主数据：共用品牌、SKU 独立主档，不复用 ECS goods_sku

- 状态：已被 ADR-0010 取代（品牌 / SKU 主数据规则仍有效，ECS 集成边界见 ADR-0010）
- 日期：2026-11-23
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0002` §7 将 SKU 与商品/库存映射列为范围外；`ADR-0003` / `ADR-0004` 确定租户隔离、发号器、聚合乐观锁与事件口径

## 背景

1. 主数据服务已有物料主档，但品牌此前只作为电商侧 SPU 的冗余字段存在，跨物料、SKU、后续采购/库存场景无法共用同一身份与编码。品牌是无层级的稳定业务对象，适合单独建主档。
2. 一个物料在不同规格、渠道或履约形态下需要多个库存量单位；这些单位需要独立编码、启停、条码和扩展属性，因此 SKU 应有自己的主数据身份，而不是物料表中的一列。
3. 电商域已有 `goods_brand` / `goods_sku`（SKU 归属 SPU，品牌与分类从 SPU 冗余）。按 `docs/adr/master-data/README.md`，电商侧表不作为主数据设计的输入或复用对象；`ADR-0002` 也明确不讨论与商品、库存的映射。两个模型并存时，必须显式写清边界，避免形成两个真源。
4. 相关代码与页面已落地，但缺少领域级决策记录；本 ADR 固化模型边界、品牌继承规则和跨服务事件口径。

## 决策

### 1. 归属与边界

- 品牌与 SKU 都放在 `zz-server-mdm` 的 `io.zz.mdm.material` 包，表前缀沿用 `md_`：`md_brand`、`md_sku`、`md_sku_attr_value`。服务内路径 `/brand/**`、`/sku/**`，网关前缀 `/mdm/**`，前端代理 `/api/mdm/**`。
- SKU 分类复用 `md_category`（`type = SKU`），SKU 属性定义复用 `md_attr`（`type = SKU`），属性值写入 `md_sku_attr_value`（无 `tenant_id`，靠 `sku_id` 隔离，随 SKU upsert 全量覆盖），附件复用 `md_attachment`（`ref_type = SKU`）。不为 SKU 新建独立的分类/属性/附件体系。
- 不修改、不迁移、不复用 ECS 的 `goods_brand` / `goods_sku`；mdm 不反向依赖 ECS。跨系统消费只承诺稳定的 `id` / `code` 与领域事件，具体字段映射另开 ADR。

### 2. 品牌归属与继承

- `md_brand` 是租户内平表：`code` 租户唯一且创建后不可变，`status = ENABLE / DISABLE` 启停，不物理删除，`version` 乐观锁。
- 物料与 SKU 均有可空 `brand_id`。规则固定为：**新增 SKU 未传 `brandId` 时继承所属物料的品牌；更新未传时沿用库中值；显式置空（`updateNullFields` 含 `brandId`）表示无品牌。** 已继承到 SKU 上的品牌在物料品牌变更时不级联，避免历史销售口径漂移；需要批量调整时走显式维护。
- 物料 / SKU  upsert 统一按「请求值 > 库中旧值 > （SKU 新增时）物料品牌」解析出 `effectiveBrandId` 后再校验品牌存在且启用。仅回传 `id / status / version` 重新启用旧记录也必须通过这一校验，禁止绕过。
- 品牌被启用的物料或 SKU 引用时禁止禁用；禁用判断只看启用状态的主档引用，不级联修改从属对象。

### 3. SKU 身份、隔离与并发

- `md_sku` 建 `tenant_id` 并继承 `UpsertTenantEntity`；`code` 租户唯一且创建后不可变；`barcode` 租户内可空唯一（空串规范化为 `NULL`，MySQL 唯一键允许多个 `NULL`）；`status` 启停，不物理删除。
- `material_id` 必填，指向启用物料，一个物料可关联多个 SKU。SKU 不重复维护计量单位，基础单位继承物料。
- `material_type` 冗余自物料用于免 join 筛选，前端不可指定。物料类型变更时由 **SKU 服务**分页处理：按主键游标遍历、CAS 更新 `material_type` / `delivery_methods` / `deliver_code` / `version`，并对每条实际变更的 SKU 发送 `SKU_UPSERTED`。物料服务不直接改 SKU 表，避免版本号漂移和下游无感。
- 履约方式 `EXPRESS / PICKUP / VERIFY / VIRTUAL` 由服务端按物料类型生成并校验：新增或物料类型变更时未声明填缺省，显式声明必须是缺省集合的非空子集。虚拟交付物编码 `deliver_code` 仅虚拟物料的 SKU 可填，切回实物时由服务端清空。

### 4. 静态字段与业务边界

- SKU 上的 `price` 是静态参考售价，促销价 / 渠道价 / 会员价与实时成交价属于销售域，不落主数据表。
- `delivery_methods` 是 SKU 的静态交付能力声明，用于主数据校验；订单行的履约方式选择仍属于交易域，不由本字段代替。
- `deliver_code` 本期只存业务编码，不校验交付物主档存在性；后续建立交付物主档时直接对接，不新增外键列。

### 5. 编码、事件与装配

- 发号场景写在实体常量：`MD_BRAND` / `MD_SKU` / `MD_SKU_CATEGORY` / `MD_SKU_ATTR`。infra `seqno_scene` 需按 `mdm.sql` 头部清单配置（`owner = ["mdm-server"]`，取号失败显式报错，不降级伪造编码）。
- 内部事件码统一命名：`MATERIAL_UPSERTED = material-upserted`、`BRAND_UPSERTED = brand-upserted`、`SKU_UPSERTED = sku-upserted`。事件只在快照实际变化时发送，载荷携带 `newValue / oldValue / operator`。
- 列表 / 详情按 ID 批量回填物料编码名称、分类名称、品牌名称，禁止循环查库；品牌 / 分类 / 物料名称仅用于展示，不作为写入真源。
- 属性值反查 SKU 使用主键游标分页，超过上限（10000 条）显式报错要求缩小筛选范围，不做静默截断。

### 6. 不做的事

- 不定义 `md_sku` 与 `goods_sku` 的字段映射、双写或迁移方案；不把 MDM 的 `price` / `delivery_methods` 当作交易真源。
- 不建品牌层级、品牌分类、品牌授权关系；不在品牌上承载销售属性。
- 不建 SKU 与供应商、仓库、库存的绑定关系；不引入 `store_id` 作为身份或隔离维度。
- 不提供从表独立接口；属性值、附件随 SKU 主表 upsert 全量维护。

## 后果

- 品牌获得独立主数据身份，物料与 SKU 的引用口径统一；SKU 可独立编码、启停、检索与发事件，能作为库存/订单等下游的稳定输入。
- 品牌继承只在创建时发生，物料改品牌不会自动重写已有 SKU；这一取舍避免历史口径漂移，代价是需要显式批量维护。
- 与 ECS `goods_sku` 的双模型并存是已知状态，集成前必须补映射 ADR；在此之前不得把两套编码当同一身份使用。
- 物料类型变更可能触发批量 SKU 事件，消费方需按幂等处理；SKU 侧 CAS 失败时物料 upsert 整体回滚，保证两边不漂移。
