# ADR-0005 行政区划主数据：迁入 mdm、按租户隔离、取消变更事件

- 状态：已接受
- 日期：2026-11-18
- 归属：`docs/adr/master-data/`

## 背景

行政区划（国家/省/市/县/乡镇）原本实现在 `zz-server-infra` 的 `io.zz.infra.region` 包中：

1. `region` 表无 `tenant_id`，靠 `TenantHandler#ignoreTable` 跳过行级隔离，属于跨租户全局共享数据；实体无审计列，由运营维护。
2. `upsert` 成功时发送 `REGION_UPSERTED` 事件，`ChangeRegionStatusHandler` 消费该事件做上下级 `status` 级联（禁用向下传播、启用向上传播），`RegionHandler` 仅打印日志。
3. 业务侧（ECS 的会员地址、门店、仓库、订单收货地址）只冗余保存 `region.code` 字符串，没有 Java 依赖、Feign 契约或 SQL 外键引用。
4. 前端封装在 `api/system/infra/region.ts`，请求走 `/api/infra/**` 代理到 infra-server；管理页在 `views/system/infra/region/`，通用组件 `RegionPicker` 在省/市/区/镇表单中复用。

随着业务发展，镇/街道维度需要允许**租户自行添加**（例如租户自建园区、片区、内部管理区块），全局唯一的一份行政区划已无法满足租户差异化维护诉求；同时行政区划在语义上是「跨业务线复用、有稳定业务身份、需要统一编码与生命周期」的基础对象，与本目录对主数据的定义一致，而与 infra 的技术基础设施职责不符。

原 `docs/adr/master-data/README.md` 仅声明 `dict` / `seqno` 不作为主数据复用对象，未对 `region` 归属作出规定；本 ADR 补齐该决策。

## 决策

### 1. 归属与边界

- 行政区划从 `zz-server-infra` 迁入 `zz-server-mdm`，包为 `io.zz.mdm.region`，表名为 `md_region`，服务内路径 `/region/**`，网关对外路径 `/mdm/region/**`，前端代理 `/api/mdm/**`。
- infra 侧不再保留 region 的任何代码、表、测试数据与 HTTP 样例；`zz-infra-api` 本来就没有 region 契约，无需清理对外的服务间接口。
- 业务表继续以字符串冗余 `region.code`（`province_code` / `city_code` / `district_code` / `town_code`），不建外键；跨系统口径保持 `region.code` 稳定，不随本次迁移改变。

### 2. 按租户隔离，镇级允许租户自行添加

- `md_region` 建 `tenant_id`，实体继承 `UpsertTenantEntity`，由 `TenantHandler` / `DataIsolationContext` 自动做行级隔离与租户填充；审计列（`creator` / `creator_id` / `create_time` / `modifier` / `modifier_id` / `modify_time`）由后端从 `WebOperator` 注入，前端不传。
- 唯一键为 `uk(tenant_id, code)`：省/市/区县的标准行政区划代码在**租户内**唯一；租户自行添加的镇/街道使用租户内唯一编码，允许不同租户出现同名或同码的自定义镇。
- 不再有「跨租户共享一份全局区划」的语义。租户初始化时需把所需省/市/区县基础数据导入本租户（`code` 沿用国家标准行政区划代码），之后各租户独立维护，互不干扰。
- 主键从 `IdType.INPUT`（id 即行政区划代码）改为 `IdType.AUTO`：`id` 退化为库内代理键，`code` 承担业务身份。历史导入脚本可以显式指定 `id`（`AUTO_INCREMENT` 允许），但不得再假设 `id == code`。
- 层级仍用 `parentId` + `level`（0 国家 / 1 省 / 2 市 / 3 县 / 4 乡镇）表达；`parentId` 指向同一租户内的父节点 id。

### 3. 取消 region 变更事件

- 删除 `RegionEventCode.REGION_UPSERTED`、`RegionUpsertedPayload`、`ChangeRegionStatusHandler`、`RegionHandler` 以及 `RegionServiceImpl` 中的 `EventProducer` 发送逻辑。
- 随之取消原「禁用父级自动级联禁用子级、启用子级自动向上启用祖先」的行为：启停状态由管理端显式维护，不再隐式改写其他区划。
- 如后续确有跨模块消费行政区划变更的需求，另开 ADR 设计契约，不在本决策内预设事件。

### 4. 不做的事

- 不在 `zz-mdm-api` 暴露 region 的服务间契约。当前业务侧只冗余存 `code`，由前端 `RegionPicker` 调用 `/mdm/region/**` 完成联动；若未来需要后端级省市区校验，另开 ADR。
- 不复用 infra 的发号器为 region 生码：标准区划沿用外部导入的行政区划代码，租户自定义镇沿用租户内唯一编码；`MdmSceneCode` 不为 region 新增场景。
- 不改动其他业务表的冗余字段与语义，`region.code` 保持连续可用。

## 后果

### 正面

- 行政区划的归属与仓库对主数据的定义一致，infra 回归纯技术基础设施职责。
- 租户隔离模型与 mdm 其它主档统一；镇级可由租户自行扩展，无需再为「全局共享数据能否写入」开特例。
- 后端跨模块 Java 依赖、Feign 契约、SQL 外键原本均为零，迁移动作集中在单模块与前端接口层。

### 代价与注意

- 每个租户需要初始化一份省/市/区县基础数据；原全局导入脚本不能直接跨租户复用，需按租户执行。
- 主键语义变化：任何以 `region.id` 作为业务编码的外部存储都需要迁移；当前已核实的业务表只存 `region.code`，不受影响。
- 状态级联能力消失，运营在禁用父级时需自行处理子级状态，避免「上级禁用、子级启用」的数据形态。
- 前端 API 目录、请求路径、页面目录与菜单路径均需同步调整；本地开发与生产菜单都已改为 `/mdm/region`。
