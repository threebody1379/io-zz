# 主数据架构决策记录（Master Data ADR）

本目录承载**主数据域**的 ADR，共用上层 [`docs/adr/README.md`](../README.md) 的编写规则；编号沿用全局序列 `ADR-000N`，不另起编号，避免同一仓库出现重复编号。

## 范围

主数据指跨业务线复用、有稳定业务身份、需要统一编码与生命周期的基础对象。目标形态是**独立服务 `zz-server-mdm`**（模块/根包 `io.zz.mdm`，表前缀统一 `md_`），不与电商 ECS 共享库表或部署单元；电商侧 `goods_*` / `wms_*` / `tms_*` 以及 infra 的 `dict` / `seqno` 不作为本目录设计的输入或复用对象。

本目录只对**需要固化「为什么这么建」的主数据模型决策**开 ADR；字段增删改等实现细节跟随代码与迁移 DDL，不单独开 ADR。

## 索引

| 编号 | 标题 | 状态 | 日期 |
| --- | --- | --- | --- |
| [ADR-0002](./ADR-0002-material-master-data.md) | 物料主数据建模（独立服务：物料 / 分类 / 单位 / 附件 / 扩展属性 / 单位换算 / 条码） | 已被 ADR-0003 取代 | 2026-11-18 |
| [ADR-0003](./ADR-0003-material-master-data-landed-scope.md) | 物料主数据落地口径（条码回表并建 tenant_id、换算单源去 to_unit_code、编码走 SeqnoClient、校验与事件边界） | 已接受 | 2026-11-18 |
| [ADR-0004](./ADR-0004-material-master-data-phase2.md) | 物料主数据二期（条码包装层级、聚合乐观锁、属性模板、变更历史、检索与子表越权防护） | 已接受 | 2026-11-18 |
| [ADR-0005](./ADR-0005-region-master-data.md) | 行政区划主数据（从 infra 迁入 mdm、按租户隔离、镇级租户可扩展、取消变更事件） | 已接受 | 2026-11-18 |
| [ADR-0006](./ADR-0006-supplier-master-data.md) | 供应商主数据（六表聚合、树形分类与变更日志、不复用物流承运商档案） | 提议 | 2026-11-18 |
| [ADR-0007](./ADR-0007-customer-master-data.md) | 客户主数据（独立主表 + 复用通用从表，不复用 ECS 会员/商户档案） | 提议 | 2026-11-19 |
| [ADR-0008](./ADR-0008-sku-and-brand-master-data.md) | 品牌与 SKU 主数据（共用品牌、SKU 独立主档） | 已被 ADR-0010 取代 | 2026-11-23 |
| [ADR-0010](./ADR-0010-ecs-sales-layer-sku-binding.md) | ECS 销售层绑定 MDM SKU（goods_spu_sku，销售价 / 履约策略独立维护） | 已接受 | 2026-11-25 |
| [ADR-0011](./ADR-0011-contract-master-data.md) | 合同主数据（甲方为公司组织，乙方为供应商或客户） | 提议 | 2026-11-26 |
| [ADR-0012](./ADR-0012-org-and-post-master-data.md) | 组织与岗位主数据（iam 下线 iam_org/iam_post，统一 `md_org.id` 身份空间） | 已接受 | 2026-11-27 |
| [ADR-0013](./ADR-0013-person-master-data.md) | 人员主数据（`md_person.id` 统一身份，账号/工作流只引用不复制） | 已接受 | 2026-11-27 |
| [ADR-0014](./ADR-0014-store-master-data.md) | 店铺主数据（ECS 门店下线，`store_id` 即 `md_store.id`） | 已接受 | 2026-11-27 |

## 贯穿约定

- 租户隔离以 `tenant_id` 为准（`TenantHandler` / `DataIsolationContext`）；`store_id` 是履约门店，不参与身份与隔离。
- 按 `docs/vibe/rules/be/zz-persistence.mdc`：可独立检索/管理的主档建 `tenant_id` 并继承 `UpsertTenantEntity`，唯一键含 `tenant_id`；从属子表/关联表不建 `tenant_id`，继承 `UpsertEntity` / `InsertEntity`，靠父 ID 隔离。
- 主档用 `status = ENABLE / DISABLE` 启停、不物理删除；从属子表可物理删除或随主对象查询过滤。
- 与电商或其他业务系统的映射与集成需另开 ADR，不在本目录借题落地。
