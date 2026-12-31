# 架构决策记录（ADR）

本目录记录**已确定、会影响长期维护方式**的决策。只写「为什么这么定」，不写操作手册（手册在 `docs/vibe/` 或各子项目 README）。

## 何时写 ADR

- 目录/分层结构变化（例：AI 上下文资产的 agent / rules / skills 分层）。
- 规范真源位置变化（例：迁移 `io-zz-be/.vibe` 至 `docs/vibe`、规则从内联拆成独立文件）。
- 跨端契约约定（例：统一返回信封、upsert 幂等语义）。
- 推翻或替代既有决策。

不需要写 ADR：纯实现细节、单次 bug 修复、临时方案。

## 命名与格式

- 文件名：`ADR-000N-kebab-case-title.md`，编号递增不复用。
- 专题子目录（如 `master-data/`）沿用全局编号，不另起序列；索引同时登记在本文件与专题 `README.md`。
- 必填小节：`状态` / `日期` / `背景` / `决策` / `后果`。
- 状态取值：`提议` / `已接受` / `已被 ADR-000N 取代` / `已废弃`。
- 修改已接受的 ADR 时**新增**一条并用「取代」关联，不直接改写历史结论。

## 索引

| 编号 | 标题 | 状态 | 日期 |
| --- | --- | --- | --- |
| [ADR-0001](./ADR-0001-ai-context-layering.md) | AI 上下文资产分层：agent / rules / skills | 已接受 | 2026-10-23 |
| [ADR-0002](./master-data/ADR-0002-material-master-data.md) | 物料主数据建模（独立服务，主数据专题） | 已被 ADR-0003 取代 | 2026-11-18 |
| [ADR-0003](./master-data/ADR-0003-material-master-data-landed-scope.md) | 物料主数据落地口径（条码回表、换算单源、编码走发号器） | 已接受 | 2026-11-18 |
| [ADR-0004](./master-data/ADR-0004-material-master-data-phase2.md) | 物料主数据二期（条码包装层级、聚合乐观锁、变更历史、检索与子表越权防护） | 已接受 | 2026-11-18 |
| [ADR-0005](./master-data/ADR-0005-region-master-data.md) | 行政区划主数据（从 infra 迁入 mdm、按租户隔离、镇级租户可扩展、取消变更事件） | 已接受 | 2026-11-18 |
| [ADR-0006](./master-data/ADR-0006-supplier-master-data.md) | 供应商主数据（六表聚合、树形分类与变更日志、不复用物流承运商档案） | 提议 | 2026-11-18 |
| [ADR-0007](./master-data/ADR-0007-customer-master-data.md) | 客户主数据（独立主表 + 复用通用从表，不复用 ECS 会员/商户档案） | 提议 | 2026-11-19 |
| [ADR-0008](./master-data/ADR-0008-sku-and-brand-master-data.md) | 品牌与 SKU 主数据（共用品牌、SKU 独立主档，不复用 ECS goods_sku） | 已被 ADR-0010 取代 | 2026-11-23 |
| [ADR-0009](./ADR-0009-wms-inventory-domain.md) | WMS 库存领域建模（LPN 唯一真源、冻结单驱动、无汇总台账） | 已接受 | 2026-11-24 |
| [ADR-0010](./master-data/ADR-0010-ecs-sales-layer-sku-binding.md) | ECS 商品改为销售层（SPU 绑定 MDM SKU，独立维护销售价与履约策略） | 已接受 | 2026-11-25 |
| [ADR-0011](./master-data/ADR-0011-contract-master-data.md) | 合同主数据（甲方为公司组织，乙方为供应商或客户） | 提议 | 2026-11-26 |
| [ADR-0012](./master-data/ADR-0012-org-and-post-master-data.md) | 组织与岗位主数据（iam 下线自建组织，统一 `md_org.id` 身份空间） | 已接受 | 2026-11-27 |
| [ADR-0013](./master-data/ADR-0013-person-master-data.md) | 人员主数据（`md_person.id` 统一身份，账号/工作流只引用） | 已接受 | 2026-11-27 |
| [ADR-0014](./master-data/ADR-0014-store-master-data.md) | 店铺主数据（ECS 门店下线，`store_id` 即 `md_store.id`） | 已接受 | 2026-11-27 |
| [ADR-0015](./ADR-0015-sns-module-first-cut.md) | SNS 模块首版：账号配置、平台适配、内容与消息 | 提议 | 2026-11-27 |
| [ADR-0016](./ADR-0016-sns-internal-im-chat.md) | SNS 内部 IM 简版：单服务内嵌 WebSocket，复用 IAM 账号 | 提议 | 2026-11-30 |
| [ADR-0017](./ADR-0017-mobile-app-expo.md) | 内部移动应用 io-zz-app：Expo 单工程、EAS Update 热更新与受控原生能力 | 已接受 | 2026-12-03 |
