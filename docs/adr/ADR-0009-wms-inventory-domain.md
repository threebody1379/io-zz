# ADR-0009 WMS 库存领域建模（LPN 唯一真源、冻结单驱动、无汇总台账）

## 状态

已接受

## 日期

2026-11-24

## 背景

`zz-server-wms` 只有空骨架；ECS 侧虽有 `wms_warehouse` / `wms_inventory` / `wms_stock_record`，但属于另一服务与另一库，不作为新服务的复用目标。MDM 的 SKU 主数据落地后，WMS 需要承接库存与库位管理。

初版按「库位 + SKU」聚合明细建模，同一 SKU 的多个批次 / 效期会混在一起，无法做 FEFO 与部分冻结。为此把物理库存明细下沉到 LPN，并围绕冻结、审计、容量校验重新收敛模型。

## 决策

### 1. 对象划分（21 张表）

| 分组 | 表 / 实体 | 职责 |
| --- | --- | --- |
| 主数据 | `wms_warehouse` / `Warehouse` | 仓库主档，租户内编码唯一，启停不物理删除，联系电话加密 |
| 主数据 | `wms_zone` / `Zone` | 库区主档，仓库内编码唯一，不持有库存数量 |
| 主数据 | `wms_location` / `Location` | 库位主档，仓库内编码唯一，维护件数 / 承重 / 容积上限 |
| 库存 | `wms_lpn` / `Lpn` | **库存数量的唯一真源**：一个物理容器，一种 SKU，一个批次 |
| 库存 | `wms_stock_policy` / `StockPolicy` | 仓库 + SKU 的安全库存配置，是唯一属于该粒度的数据 |
| 库存 | `wms_stock_freeze` / `StockFreeze` | 冻结单真源：一个 LPN 的一笔部分冻结，支持多笔叠加 |
| 单据层 | `wms_inbound_order` + `wms_inbound_item` | 入库单（采购 / 退供 / 客户退货） |
| 单据层 | `wms_outbound_order` + `wms_outbound_item` | 出库单（销售 / 领料） |
| 单据层 | `wms_transfer_order` + `wms_transfer_item` | 调拨单（仅跨仓货权转移，含在途与双方确认） |
| 作业层 | `wms_wave` + `wms_wave_item` | 波次，出库拣货分组调度，不持有库存 |
| 作业层 | `wms_pick_task` / `PickTask` | 拣货任务（库位 + LPN + SKU 作业单元） |
| 作业层 | `wms_check_task` / `CheckTask` | 复核任务（发货前复核） |
| 作业层 | `wms_quality_task` / `QualityTask` | 质检任务（流程状态 + 最新结论快照，不持有冻结真值） |
| 作业层 | `wms_quality_inspection` / `QualityInspection` | 检验记录（每轮一条 append-only，结论与检验数量真值） |
| 作业层 | `wms_quality_disposition` / `QualityDisposition` | 不合格处置记录（复检 / 让步 / 挑选 / 退货 / 报废 / 返工 + 审批回写） |
| 作业层 | `wms_stock_check` + `wms_stock_check_item` | 盘点单（账面实时查 LPN，差异走 ADJUST） |
| 流水 | `wms_stock_record` / `StockRecord` | append-only 出入库流水，库存变动唯一审计入口，也是单据 / 任务的执行明细 |
| 日志 | `wms_log` / `Log` | append-only 通用变更日志（`ref_type + ref_id` 定位），记录主数据 / 单据 / 任务的字段级变更；库存数量变动不记此表 |

不建 `wms_inventory` 汇总台账：仓库 / SKU 级库存按需聚合 LPN 查询（配合 `SimpleStatHelper`），避免手工维护派生账与三表 CAS。

### 2. 层级、批次与效期

- 仓库 → 库区 → 库位 → LPN；库区通过库位反查，不在 LPN 上冗余。
- 一个 LPN 只装一种 SKU、一个批次；同一 SKU 可有多个不同批次 / 效期的 LPN，拣货按 FEFO。
- 本期不做混装 LPN、LPN 嵌套、拆托 / 合托；混装拆成多个 LPN。
- `sku_id` 指向 MDM `md_sku.id`，不复用 ECS `goods_sku`；名称 / 编码为写入时快照，不建跨库外键。
- `batch_no` / `expiry_date` 的必填性由服务层按物料的 `BATCH_MANAGED` / `EXPIRY_MANAGED` 特性位校验。

### 3. 冻结模型

- 冻结单是冻结数量的真源；`wms_lpn.frozen_qty` 是**查询缓存**，不是真值。
- 缓存恒等式：`lpn.frozen_qty = Σ(有效冻结单.freeze_qty - released_qty)`；仓库级冻结量再按 LPN 聚合。
- 事务顺序固定：**冻结单 insert/update → CAS 更新 LPN → insert 流水**，三者同本地事务原子提交；版本冲突直接拒绝，不重试覆盖。
- 部分解冻多次累加 `released_qty`，状态由服务层按数量关系推进，并由数据库 CHECK 兜底；每笔解冻写一条 `UNFREEZE` 流水，回填原冻结单。
- 整 LPN 不可用通过 `freeze_qty = total_qty` 的冻结单表达，不再设独立的库存状态字段。
- 定时对账按 LPN 聚合冻结单剩余量与缓存比对，建议线上 5 分钟 / 次并配差异告警。差异必须**先分类再处理**：
  1. **纯缓存漂移**（LPN 的 `available_qty` / `locked_qty` / `total_qty` 本身正确，仅 `frozen_qty` 与冻结单汇总不符）：由对账任务以冻结单为真源**只修正 `frozen_qty`**，并写含操作人与差异原因的审计日志；不生成 `stock_record`（这不是库存变动）。禁止业务代码绕过此受控路径直接 `update`。
  2. **冻结单本身错误**（已导致 `available_qty` 与冻结单不匹配，真实业务状态也错）：走正常 `FREEZE` / `UNFREEZE` 补单 + 流水修正业务状态，缓存随同事务更新。
- **禁止用 `ADJUST` 修复冻结差异**：`ADJUST` 会改变 `total_qty`，语义是盘点盈亏，不是缓存同步。同样不能对纯缓存漂移补 / 冲冻结单——那会二次扣减或释放 `available_qty`，把正确的库存改错。
- 这是工程取舍：以少量对账补偿，换取 LPN 查询无需关联冻结单。若团队不愿维护冗余，可删掉缓存字段改为实时 join 聚合，代价是所有 LPN 查询都要关联冻结表。

### 4. 流水模型

- `StockRecord` append-only，继承 `InsertTenantEntity`，有 `tenant_id` 但不设 `modifier*` 列。
- 变动前后数量**不逐列存储**，统一写入 `quantity_snapshot`（json，`@TableField(typeHandler = Jackson3TypeHandler.class)` + 强类型 `QuantitySnapshot`）。这些字段只做审计记录、不参与任何查询 / 筛选，也不建 json 索引；按项目约定 `ext` 同样只放非检索字段。
- JSON 内部分两层：`wh.*` 是仓库级聚合快照（available / locked / frozen，由 LPN 聚合计算），仅用于审计复盘与报表；**禁止用于库存分配、扣减、冻结判断**。`lpn.*` 是 LPN 自身三态与总量（available / locked / frozen / total），是追溯与对账依据。
- 做出这个取舍是因为 14 个 before/after 列在审计场景下几乎不参与筛选，逐列存储徒增表宽；收敛为 JSON 后结构可扩展（新增状态桶无需加列），代价是无法按快照值做 SQL 筛选，且需通过强类型 DTO 保证类型安全。
- 业务类型枚举：`PURCHASE_IN` / `RETURN_IN` / `PUTAWAY` / `ORDER_RESERVE` / `ORDER_RELEASE` / `FREEZE` / `UNFREEZE` / `ORDER_SHIP` / `TRANSFER_OUT` / `TRANSFER_IN` / `ADJUST` / `LOCATION_MOVE`。
- `PUTAWAY` 承接在途 / 未上架 LPN 上架：源 `location_id` 可空、目标库位必填、`direction = NONE`、总量不变。`LOCATION_MOVE` 用于已上架库位间转移。
- 冻结单 `location_id` 必填：只允许冻结已上架 LPN；该字段是冻结发生地快照，LPN 后续转移时不刷新，按库位统计当前冻结量以 LPN 当前库位为准。

### 5. 单据层与作业层：薄单据模式

**单据层**按业务语义拆三套头表，而不是一张通用表加 `order_type`：入库的供应商/收货、出库的客户/波次/发货、调拨的在途与双方确认字段差异大，塞进一张表只能取交集。

- `wms_inbound_order`：采购入库 / 退供入库 / 客户退货入库；不设调拨移入类型。
- `wms_outbound_order`：销售出库 / 领料出库；收货人电话加密存储；不设调拨移出类型。
- `wms_transfer_order`：**仅跨仓货权转移**，含在途与双方确认。一张调拨单驱动两端流水，不再额外生成 inbound / outbound 单，避免货权双真源；同仓移位不建调拨单，直接 `LOCATION_MOVE` 流水。调出在同一事务内扣减源 LPN 可用量并写 `TRANSFER_OUT`，同时按调拨明细在调入仓生成 `location_id = null` 的在途 LPN 并写 `TRANSFER_IN`；调入确认时对该在途 LPN 执行 `PUTAWAY`。
- 盘盈 / 盘亏不建入 / 出库单，走盘点单 + `ADJUST` 流水。

**薄的含义**：头表只记单据级信息（单号、类型、状态、仓库、上游单号、往来方、计划时间），不存库存数量快照；明细表只记**计划 + 作业进度**（SKU、批次、效期、计划量、实收/拣出/发运量）。这些进度字段是作业记录，**不是库存余额**，禁止用于分配、扣减、冻结判断。一行可能绑定多个 LPN，LPN 关系由流水反查，不在明细行挂单个 `lpn_id`。

**库存执行结果只在流水**：`StockRecord.source_type / source_id / source_item_id` 把流水归属到来源单据或任务，`source_type` 取 `INBOUND / OUTBOUND / TRANSFER / PICK_TASK / CHECK_TASK / QUALITY_TASK / STOCK_CHECK / SYSTEM`。明细与任务上的实收 / 拣出 / 复核 / 发运量是**作业进度缓存**，与作业同事务写入，可用于列表展示与进度对账，但禁止用于库存分配、扣减、冻结判断，禁止直接改这些字段充当库存变更。库存层面的已执行量按需聚合流水；单据状态由服务层按作业与流水推进。

**作业层**：

- `wms_wave` + `wms_wave_item`：波次是调度分组，不持有库存；释放后生成拣货任务。
- `PickTask`：一条任务绑定库位 + LPN + SKU 的待拣数量。出库单进入 `ALLOCATED` 时按分配结果写 `ORDER_RESERVE`（available → locked，来源归属出库单），波次与拣货任务只在已锁定库存上执行；拣货确认只推进任务进度、不再改库存，拣货失败 / 取消写 `ORDER_RELEASE` 释放该任务对应锁定，复核通过后 `ORDER_SHIP` 才扣减 locked。
- `QualityTask` + `QualityInspection` + `QualityDisposition`：任务只承载流程状态（`PENDING / HOLD / DISPOSING / CLOSED`）与最新结论快照；每轮判定写一条 append-only 检验记录（结论与合格 / 不合格数量真值，`round` 递增 + `predecessorId` 成链）；不合格后必须经一条处置记录（`RECHECK / CONCESSION / SORT / RETURN / SCRAP / REWORK`）才能推进，审批由上层驱动、WMS 只回写结果。判定不合格生成 `StockFreeze` 冻结单；复检合格 / 挑选部分合格 / 让步 / 退货 / 报废按数量生成 `UNFREEZE` 流水，复检仍不合格则维持冻结并回到 HOLD 可再次处置。冻结数量真值始终在冻结单，任务只保留 `freezeId` 追溯。
- `wms_stock_check` + item：盘点账面数量从 LPN **实时查询，不落快照**；差异确认审批后生成 `ADJUST` 流水，不在盘点表维护库存。

所有头表与作业任务继承 `UpsertTenantEntity`，`code` 租户内唯一并发号；`inbound_item` / `outbound_item` / `transfer_item` / `wave_item` / `stock_check_item` / `wms_quality_disposition` 是从属于已隔离父表的子表，按 `zz-persistence` 规范**不建 `tenant_id`、继承 `UpsertEntity`**；`wms_quality_inspection` 是 append-only 子表（继承 `InsertEntity`，无 modifier），更新只能新增轮次。以上均以子表为入口的查询必须先经父表确认归属。`wms_log` 同为 append-only 且无 `tenant_id`（继承 `InsertEntity`），靠 `ref_type + ref_id` 间接隔离，查询同样必须先经主表校验归属。

### 6. 索引与约束

- `wms_lpn`：`uk(tenant, warehouse, code)`；FEFO 走 `idx(tenant, warehouse, sku, expiry_date)`；数量 CHECK 保证三态非负且 `total = available + locked + frozen`。其中 `available >= 0` 与总和等式在库层面已等价保证 `locked + frozen ≤ total`；但「本次新增冻结 ≤ 操作前 available」是增量约束，CHECK 无法表达，必须由服务层前置校验 + `version` CAS 保证。
- `wms_stock_freeze`：`idx(tenant, lpn_id, status)` 高频复合索引；数量 CHECK 与状态 CHECK 分别保证 `0 <= released_qty <= freeze_qty` 以及 `status` 与已释放量的对应关系。
- 所有表 `ext` json **只放非检索扩展字段**，禁止塞入筛选条件或建 json 索引。
- CHECK 依赖 MySQL ≥ 8.0.16，部署前需确认版本。
- 重量 / 体积单位与 MDM 对齐为 kg / cm³（物料 `md_material.weight/volume`）；当前 `md_sku` 没有规格级重量 / 体积，多规格 SKU 需 MDM 补字段后 WMS 才能按规格取值。

### 7. 强制不变量（纳入 CR 检查清单）

1. 冻结只能扣减 `available_qty`；`locked_qty` 与已冻结部分禁止再次冻结。
2. 同一 LPN **有效冻结之和 ≤ `total_qty - locked_qty`**，且**新增冻结量 ≤ 当前 `available_qty`**。注意不是「有效冻结之和 ≤ `available_qty`」：已冻结部分已经从 available 中扣除，该公式会错误拒绝本可执行的冻结。
3. 解冻数量不能超过本冻结单剩余未解冻额度，禁止超解冻。
4. 销售出库（`ORDER_SHIP`）只扣减 `locked_qty`；需要直接消耗 `available_qty` 的业务必须先 `ORDER_RESERVE` 转锁定再出库。`ADJUST` 只用于盘点盈亏校正，不作为出库手段，也不用于修复冻结缓存差异。
5. `LOCATION_MOVE` 只改 LPN 库位相关字段，所有数量不动；冻结单完全不动，其库位快照保留冻结那一刻的值。
6. `PUTAWAY` 把 `location_id = null` 的在途 LPN 绑定目标库位，`total_qty` 不变，方向为 `NONE`。
7. 所有库存变更走 LPN `version` CAS，冲突直接拒绝，不重试覆盖。
8. 禁止业务代码绕过 `stock_record` 直接更新 LPN / 冻结单数量；任何库存变动必须生成一条 append-only 流水。唯一例外是对账任务对**纯缓存漂移**的受控修复：只修正 `frozen_qty` 等缓存字段，写含操作人与差异原因的审计日志，不生成流水，也绝不动 `available_qty` / `locked_qty` / `total_qty`。
9. 安全库存预警用 `sum(LPN.available_qty) - safety_stock`，聚合结果只做预警，不参与库存分配逻辑。
10. 薄单据禁止在单据头 / 明细 / 作业任务上存「库存余额 / 剩余量」；明细与任务中的实收 / 拣出 / 复核 / 发运量是作业进度缓存（随作业同事务推进、需对账），不是库存余额。库存执行量只能按 `stock_record(source_type / source_id / source_item_id)` 聚合，禁止用这些字段做库存判断或直接 `update` 它们充当库存变更。
11. 无 `tenant_id` 的六张表（inbound_item / outbound_item / transfer_item / wave_item / stock_check_item 继承 `UpsertEntity`，wms_log 继承 `InsertEntity`）以自身为入口查询时必须先经父表确认归属，防止跨租户越权。
12. 跨仓调拨只由 `transfer_order` 驱动两端流水，禁止再生成 inbound / outbound 单；同仓移位只写 `LOCATION_MOVE` 流水，不建调拨单。

### 8. 并发控制

- 库位已占用 = 该库位下所有 LPN 的 `qty × unit_weight` / `qty × unit_volume` 之和；并发上架会在数据库层超容。
- 低频人工上架可只在业务层校验；自动化立库、高频波次上架必须加**库位维度锁**（分布式锁或库位乐观锁）。
- 库区 / 库位 `DISABLE` 只阻止新 LPN 上架 / 入库，已在库 LPN 仍可出库、转移、盘点、冻结，避免库存卡死。

### 9. 枚举与命名

- 各实体内枚举（`WarehouseType` / `LocationType` / `LpnType` / `FreezeStatus` / `StockBizType` / `Direction` / `InboundType` / `InboundStatus` / `OutboundType` / `OutboundStatus` / `TransferStatus` / `WaveStatus` / `PickStatus` / `CheckTaskStatus` / `QualityResult` / `StockCheckStatus`）统一由 `/web-options` 下发，前端只做展示映射，不作为唯一真源。
- 枚举名以字符串落库，Java 侧维护唯一常量定义并做入参校验，不建字典表。

### 10. 代码组织（domain 分包）

21 个实体不放在单一包，按业务模块拆分，避免单包类过多：

- `io.zz.wms.core.domain`：仓储主数据（`Warehouse` / `Zone` / `Location`）、库存核心（`Lpn` / `StockPolicy` / `StockFreeze` / `StockRecord`）与通用变更日志（`Log`）。
- `io.zz.wms.inbound.domain`：入库单与明细。
- `io.zz.wms.outbound.domain`：出库单与明细、波次、拣货任务、复核任务。
- `io.zz.wms.transfer.domain`：调拨单与明细。
- `io.zz.wms.quality.domain`：质检任务。
- `io.zz.wms.stocktake.domain`：盘点单与明细。

跨包引用以 `io.zz.wms.core.domain` 的基础对象为准；实体内的静态枚举继续留在各自实体类中，不抽公共包。

### 11. 边界澄清与取舍

- **冻结缓存的读法**：业务一律读 `lpn.frozen_qty`，禁止在分配 / 扣减 / 冻结判断中实时 sum 冻结单；实时性由「冻结单 → CAS 更新 LPN → 流水」同事务提交保证，异步对账只做兜底修复，不作为主流程。
- **在途 LPN 不冻结**：冻结单 `location_id` 必填，未上架 / 在途（`lpn.location_id is null`）的 LPN 不支持冻结；若未来要到货冻结 / 在途隔离，需放开该字段可空并重新定义库位快照口径。
- **盘点账面口径**：`STATIC` 盘点必须由服务层在盘点范围内加盘点锁（暂停该范围库存变动）后再开账，否则「账面 vs 实盘」不可信；`DYNAMIC` 盘点的差异是「当前账面 vs 实盘」，存在漂移，差异确认时需二次复核。模型不存账面快照。
- **锁定明细不建表**：不建 `wms_stock_lock`；`ORDER_RESERVE` / `ORDER_RELEASE` 必须带 `source_type = OUTBOUND` + `source_id` + `source_item_id` + `related_order_no`，按出库单聚合流水即得净锁定量，并支持按订单部分释放。若未来出现「按订单高频部分释放 / 锁定明细查询」，再补锁定表与冻结模型对齐。
- **快照字段只做展示**：`sku_name` / `warehouse_name` / `location_code` 等写入时快照不回刷，禁止作为筛选或 join 键；跨表关联一律用 id，检索也优先用 id。
- **子表禁止独立入口**：六张无 `tenant_id` 的表（五张子表 + `wms_log`）不注册为独立 REST 查询 / 导出入口，只能通过父表关联查询；纳入 CR 检查清单，防止漏 join 越权。
- **日志职责边界**：`wms_log` 只记字段级变更（前后快照 + 摘要），库存数量变动一律走 `stock_record`，二者不重复；快照与摘要中的敏感字段（`contact_phone` / `consignee_phone`）须先按 `MaskType.MOBILE` 掩码再写入，明细行变更记父单据的 `ref_type + ref_id`。
- **编码与格式**：`code` 前缀由 SeqnoClient 保证，数据库仅保证租户内唯一，不校验前缀；外部传入（如扫码 LPN）由业务层按场景校验格式。
- **`quantity_snapshot` 禁用业务化**：禁止用 `JSON_EXTRACT` 把快照值用于库存判断或筛选；CR 与单元测试共同拦截，对账脚本解析缺字段要告警。
- **后续扩展（不进本期基线）**：高频上架可加库位容量缓存表（同样异步对账，不作真源）；报表 / 安全库存预警可加仓库 SKU 汇总视图或缓存表（禁止作为分配扣减依据）；单品 SN 序列化需独立 SN 表；复杂物流单可另建承运商 / 物流表。FEFO 为默认拣货策略，若需按仓库切换为 LIFO 等，在 `wms_stock_policy.ext` 承载，当前不实现。

## 后果

**正向**：

- 批次 / 效期天然落在 LPN 上，FEFO、部分冻结、按批次追溯都可直接在 LPN 粒度完成。
- 没有手工维护的汇总台账，库存变动只需 CAS LPN + 写流水（冻结时加冻结单），一致性面收敛。
- `quantity_snapshot` 用 `wh` / `lpn` 两层结构隔离审计快照与业务真值，且 JSON 不参与查询从机制上避免被误用为筛选条件。

**代价与后续**：

- 仓库 / SKU 级查询需要聚合 LPN；`frozen_qty` 缓存需要定时对账与受控补偿机制。
- 盘点单、质检任务、复核任务已纳入基线，但审批流本身（盘点差异审批 / 质检判定审批）由上层流程或外部系统驱动，WMS 只落任务状态与结果，不内建审批引擎。
- 多规格 SKU 的规格级重量 / 体积需 MDM 侧补字段。
- 若指定库位拣货成为主场景，可再加 `idx(tenant, warehouse, location, sku, expiry_date)`；当前仓库级 FEFO 索引已覆盖主要路径。
- `decimal(18,3)` 满足当前汽配零部件场景；若引入称重散料，需评估扩展到 `decimal(18,6)`。
- `related_order_no` 当前 `varchar(64)`；若上游单据号带渠道前缀导致超长，按需扩到 128。
- 若报表出现「按 SKU 查全部冻结单」的高频场景，可再加 `idx_wms_stock_freeze_tenant_sku (tenant_id, sku_id)`；当前不加。
- `quantity_snapshot` 是 JSON、数据库无 schema 约束：Java 侧已用强类型 `QuantitySnapshot` 序列化；还需单元测试覆盖所有 `biz_type` 校验快照结构，对账脚本解析 JSON 时遇字段缺失要告警。
- 需配套输出：LPN 冻结对账 SQL、库位容量对账 SQL、`seqno_scene` 初始化数据。
