# ADR-0014 店铺主数据：ECS 门店下线，`store_id` 即 `md_store.id`

- 状态：已接受
- 日期：2026-11-27
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0005` 确立 `region.code` 冗余口径；本 ADR 补记 ECS merchant / merchantStore 下线、门店统一由主数据维护的既成决策
- 性质：追溯性 ADR，固化已落地实现，不是待实施提案

## 背景

1. ECS 原自建 `merchant` / `merchant_store` / `merchant_attachment` 表达门店与商户，订单、支付、购物车各自持有门店字段，门店编码 / 名称随单冗余，跨系统对账时门店身份容易漂移。
2. 迁移已完成：`order.sql:12-18` 明确「`store_id` 是履约门店（主数据 `md_store.id`）」并 `drop merchant_id` / `drop table merchant_attachment, merchant_store, merchant`；`pay.sql:47`、`cart.sql:12` 同口径。根 `README.md:92`、`agent.md:27`、`io-zz-fe/AGENT.md:334` 均记录「门店统一由主数据 `md_store` 维护，`store_id` 不参与租户隔离」。
3. 门店分线上 / 线下 / 虚拟三类，各自参数结构不同；需要一种可扩展但不把 `ext` 当业务真源的建模方式。
4. 与 WMS 仓库、region 区划的边界此前只散落在代码注释与 ADR-0005 / ADR-0009 中，本 ADR 一并固化：仓库归 WMS 自持，区划以 `region.code` 字符串冗余，均不建外键。

## 决策

### 1. 归属与边界

- 店铺归 `zz-server-mdm` 的 `io.zz.mdm.store` 包，服务内路径 `/store/**`，网关 `/mdm/**`，前端代理 `/api/mdm/**`；前端 API `api/mdm/store.ts`，页面 `views/mdm/store/store/`，菜单「主数据 > 店铺 > 店铺维护」（C 菜单 path 即页面目录）。
- ECS 不再建门店实体与表，也不提供门店维护页面；订单 / 支付 / 购物车只存 `md_store.id`，前端门店下拉统一从 `/mdm/store/list` 获取（线下门店传 `storeType = OFFLINE`）。
- 对外契约 `MdmStoreApi.list` 是唯一集成入口，`StoreVO` 只含 `id / code / name / storeType / status`，**不含 `config` / `phone` / 地址**；服务端没有单独实现该接口的控制器，由 `StoreController /list` 返回的 `StoreDTO`（字段为 `StoreVO` 超集）做 JSON 兼容。
- `store_id` 是履约门店，用于订单归属、线下支付门店号与对账；**不作为身份主键、不作为租户隔离维度**，隔离统一由 `tenant_id` 承担。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 店铺主档 | `md_store` | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变，缺省走 `MD_STORE` 发号；`store_type = ONLINE / OFFLINE / VIRTUAL` **创建后不可修改**；`phone` 加密；`config` 类型化 JSON；`version` 聚合锁；`status` 启停 |
| 联系人 / 地址 / 附件 / 日志 | `md_contact` / `md_address` / `md_attachment` / `md_log`（foundation 通用表） | `UpsertEntity` / `InsertEntity` | `ref_type = STORE`、`ref_id = store.id`；无 `tenant_id`，靠引用间接隔离；随主表 upsert 全量维护；日志 append-only 且敏感字段掩码 |

店铺分类复用 `md_category(type = STORE)`；主表 `address` 是纯文本展示字段，结构化地址在 `md_address`。DDL 真源是 `mdm.sql`（店铺域自 L536 起），字段变更随基线 DDL 走。

### 3. 类型化配置

- 参数放主表独立 `config` JSON 列，**不放 `ext`、不建独立配置表**；`ext` 只是通用扩展字段。前端动态表单用的 `WebOption.ext` 是 web-options 的元信息字段，与数据库 `ext` 列无关。
- `StoreType` 枚举绑定 `configClass`：`OFFLINE` → `OfflineStoreConfig`（`terminalNo` 收银终端号 + 省 / 市 / 区县名称与 `code`，均必填）、`ONLINE` → `OnlineStoreConfig`（`platformType`：`TAOBAO / JD / DOUYIN / PDD / OTHER`）、`VIRTUAL` → `VirtualStoreConfig`（无专属字段，可空）。写入按 `storeType.getConfigClass()` 反序列化并调用 `IStoreConfig.check()`；`VIRTUAL` 允许 `config` 为空。
- `OfflineStoreConfig` 的 `provinceCode` / `cityCode` / `districtCode` 对应 `md_region.code`，只作展示与检索，**不参与租户隔离**；服务层不校验这些 code 在 `md_region` 中存在（延续 ADR-0005 的字符串冗余口径）。
- 类型化配置需要三处同步：后端参数类、`StoreType.configClass`、`web-options` 下发的 `fields` 元信息（`ConfigFieldUtils.getConfigFields` 生成）。新增字段必须同时改三处，否则前端表单与后端校验不一致。

### 4. 并发、隔离与校验

- 主表 `version int unsigned` 是聚合乐观锁：主表与从表变更都先执行 `where id = ? and version = ?` 抢占版本，影响 0 行返回「已被他人修改，请刷新后重试」，在写从表前拦截；仅改从表也推进版本；列表 / 详情返回 `version`，更新必须回传。未使用 MyBatis-Plus `@Version` 插件。
- `code` 缺省由 `MD_STORE` 发号器生成（`pattern = MDST${seq:6}`，`owner = ["mdm-server"]`，`reset_type = NONE`）；允许显式传入以支持历史导入，`uk(tenant_id, code)` 保证唯一，更新时强制回填库中值。
- 从表归属校验：写入时固定回填 `ref_type = STORE`、`ref_id = store.id`；更新子表时校验行属于当前店铺，否则报「联系人 / 地址 / 附件不属于当前店铺」；查询按 `refType + refId ∈ 主表 ID 集合` 批量装配，禁止循环查库。
- `phone` 用 `@EncryptField(maskType = MOBILE)` 确定性加密，空串规范化为 `NULL`；只支持 `=` / `IN`，不纳入 `keyword`（`keyword` 只匹配 `code` / `name` / `short_name`）。日志快照对 `phone` / `email` / `contactPhone` 等字段掩码后再写入。
- 主联系人 / 默认地址用 `feature` 位（`PRIMARY` / `DEFAULT`）表达，每主档最多一条由服务层保证（MySQL 无部分唯一索引）。
- MDM 侧 upsert 只设置 `status`，**没有「被引用时禁止禁用」的服务端校验**；真正的停用拦截在 ECS 消费侧：下单要求门店存在、`ENABLE`、`storeType = OFFLINE`，建支付单同样校验存在且启用。

### 5. 集成边界与事件

- 订单列表按 `order.storeId` 经 `MdmStoreApi.list` 批量回填门店档案（非落库字段）；支付单只落 `storeId`，不存编码 / 名称快照。
- 线下支付门店号在渠道调用时按 `pay_order.store_id` 回查 `md_store.code`：微信 `store_info.id`、支付宝 `store_id` 都取该编码；渠道商户配置（商户号 / 密钥等）来自 `PayChannel` / `WechatChannelConfig`，与 `md_store.config` 解耦。
- `OfflineStoreConfig.terminalNo` 注释虽写「线下支付渠道使用该终端号」，但 `StoreVO` 不含 `config`，支付处理器实际取订单自身的 `terminalNo`；该字段当前只作门店档案维护，不进支付请求。
- 店铺 upsert **不发领域事件**，只写 `md_log(ref_type = STORE)`；下游如需感知门店变更，另开 ADR 设计契约，不在本决策内预设 `STORE_UPSERTED`。
- WMS 的 `wms_warehouse` / `wms_zone` / `wms_location` 归 WMS 自持（ADR-0009），`wms_warehouse` 不持有 `store_id`，`md_store` 也不引用仓库；`WarehouseType.STORE`（门店仓）只是枚举值，不是外键。

### 6. 不做的事

- 不恢复 ECS `merchant` / `merchantStore` 模型，不在订单 / 支付表冗余门店编码或名称。
- 不把 `store_id` 作为租户隔离或身份维度；不把门店作为供应商、客户、组织的主表字段。
- 不为店铺建独立配置表，不把类型化参数塞进 `ext`；不校验 `region.code` 是否存在。
- 不提供联系人 / 地址 / 附件的独立增删改查接口，不发变更事件，不把 WMS 仓库纳入店铺主档。

## 后果

### 正面

- 门店身份在订单、支付、购物车、前端下拉之间统一为 `md_store.id`，线下支付门店号按 ID 回查编码，不再出现多份门店快照对不上。
- 类型化 `config` 以主表 JSON + 校验接口承载三类门店差异，既避免建多张配置表，也避免 `ext` 退化为无约束业务真源。
- 聚合乐观锁与 foundation 通用从表复用，使店铺的隔离、并发、审计口径与供应商 / 合同一致。

### 代价与注意

- 类型化配置三处同步（后端参数类 / `configClass` / 前端元信息）是易漏点；新增字段漏改任一处会导致前端可填但后端丢弃，或后端要求但前端无入口。
- `store_type` 创建后不可改：线上 / 线下 / 虚拟之间切换只能新建门店再迁移引用，历史订单仍指向旧门店。
- 无领域事件：下游只能按 ID 回查或在消费时校验状态，门店改名 / 改编码不会被推送；如需缓存失效或联动需另开 ADR。
- 「被引用禁止禁用」缺位：禁用门店后 ECS 侧下单、建支付单会失败，但 MDM 管理端不会阻止禁用；运营需自行确认在途订单。
- `code` 是渠道侧门店号（微信 / 支付宝据此对账），必须保持稳定；发号场景 `MD_STORE` 未配置或 infra 不可用时创建接口显式失败，不降级伪造编码。
- `phone` 加密后只支持等值检索，不能做模糊搜索；主联系人 / 默认地址唯一由服务层保证，并发下理论上可能出现两条标记。
