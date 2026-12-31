# 工单系统模块（zz-server-ticket）—— AI 必读

本文件是 **工单系统（Ticket）模块** 的局部规范入口，面向 CodeBuddy / Cursor / Claude Code 等 AI 编程工具。
全局铁律以 `io-zz-be/AGENT.md`（§2 铁律、§3 规范索引）与 `docs/vibe/skills/be/*` 模板为准，**本文件只补充工单域特有的模型与路径，不覆盖全局规则**。

## 1. 模块定位

承接企业内部的「工单 / 报障 / 需求 / 投诉」类事务的建单、流转与统计。当前已落地工单主档、工单类型配置、SLA 配置、自动分派与沟通记录，并通过 `flow-server`（Flowable）审批流驱动解决/关闭等关键状态（详见 §7）。后续子能力（附件等）按 §6 扩展。

| 项 | 值 |
| --- | --- |
| 模块 artifactId | `zz-server-ticket`（聚合） / `zz-ticket-server`（业务） / `zz-ticket-api`（跨服务契约） |
| 业务根包 | `io.zz.ticket` |
| 启动类 | `io.zz.ticket.IoTicketApplication` |
| 服务名 / 端口 | `ticket-server` / **8097** |
| 网关路由前缀 | `/ticket/**` → `http://127.0.0.1:8097`（StripPrefix=1） |
| 前端代理前缀 | `/api/ticket` → 同上（vite 开发代理直连 8097） |
| 完整资源路径 | `服务前缀/资源`，如 `/ticket/ticket/page`（第一 `ticket` 为路由前缀，第二 `ticket` 为 Controller `@RequestMapping("/ticket")` 资源根） |

## 2. 目录结构（当前）

```
zz-server-ticket/
├── pom.xml                  # 聚合：server + api
├── api/                     # zz-ticket-api：对外 @HttpExchange 契约（初期空，与 ecs/api 同构）
│   └── pom.xml
└── server/                  # zz-ticket-server
    ├── pom.xml
    └── src/main/java/io/zz/ticket/
        ├── IoTicketApplication.java
        └── ticket/          # 工单域（根包 io.zz.ticket.ticket）
            ├── entity/Ticket.java        # 主档 + Feature/Priority/Status 枚举（分类改引用 ticket_category）
            ├── entity/TicketCategory.java # 工单分类（树形，运行时动态维护，参考 ReportCategory）
            ├── entity/TicketType.java    # 工单类型配置（含流程模板编码绑定）
            ├── entity/TicketCommunication.java # 沟通记录（一对多，Type/Direction 枚举）
            ├── dao/TicketMapper.java
            ├── dao/TicketCategoryMapper.java
            ├── dao/TicketTypeMapper.java
            ├── dao/TicketCommunicationMapper.java
            ├── service/TicketService.java # ListReq/PageReq/ProcessReq/UpsertDTO/ApprovalDTO/TicketDTO（静态内部类）
            ├── service/TicketCategoryService.java
            ├── service/TicketTypeService.java
            ├── service/TicketCommunicationService.java
            ├── service/BeanConverter.java  # 工单域唯一转换器（所有 Entity→DTO 映射）
            ├── service/impl/TicketServiceImpl.java # 查询 + 动作分发（不承载动作逻辑）
            ├── service/impl/TicketCategoryServiceImpl.java
            ├── service/impl/TicketTypeServiceImpl.java
            ├── service/impl/TicketCommunicationServiceImpl.java
            ├── processor/TicketProcessor.java      # 动作接口：Action 枚举 + ProcessContext + ProcessResult
            ├── processor/AbstractTicketProcessor.java # 公共写入/SLA/事件/自动分派/审批回写口径
            ├── processor/impl/*Processor.java      # 每个写动作一个 @Component（CREATE/审批/认领/分派...；更新走 TicketService.upsert）
            ├── controller/TicketController.java
            ├── controller/TicketCategoryController.java
            ├── controller/TicketTypeController.java
            ├── controller/TicketCommunicationController.java
            ├── event/inner/TicketEventCode.java
            ├── event/inner/payload/TicketUpsertedPayload.java
            ├── event/inner/handler/TicketHandler.java
            ├── event/outer/FlowInstanceFinishedEventCode.java   # 订阅 flow 终态事件码（serverName=flow-server）
            ├── event/outer/payload/FlowInstanceFinishedPayload.java
            ├── event/outer/handler/FlowInstanceFinishedHandler.java
            └── package-info.java
    └── src/main/resources/
        ├── application.yml
        └── application-local.yaml        # 端口 8097、本地库 zz_ticket、加密密钥、静态服务列表
    └── src/test/resources/
        ├── mysql/ticket.sql              # 建表脚本（含全部基类字段）
        ├── http/ticket.http              # 接口自测
        ├── http/ticket-category.http     # 工单分类接口自测
        ├── http/ticket-type.http         # 工单类型接口自测
        └── http/ticket-communication.http # 沟通记录接口自测
```

## 3. 领域模型：工单（Ticket）

工单主档为**需租户隔离**的主表（`tenant_id` 必填）；优先级 / 状态为后端枚举，分类引用动态维护的 `ticket_category` 表：

| 字段 | 类型 | 说明 | 前端 |
| --- | --- | --- | --- |
| `id` | Long | 主键 | 不展示 |
| `code` | String | 工单编号，按租户唯一；**创建后不可修改** | 编辑态禁用 |
| `title` | String | 标题 | 必填 |
| `content` | String | 内容/描述 | 多行文本 |
| `bizType` / `bizNo` | String | 发起工单的业务类型（业务侧大写代码，如 `ORDER` 订单、`AFTER_SALE` 售后）与业务单号（如订单号）；跨域引用刻意保持 String 不建枚举，空表示非业务单据发起 | 表单文本 + 列表/详情展示（`bizType`/`bizNo` 可精确查询） |
| `typeId` / `typeName` | Long / String | 工单类型ID与创建时名称快照；类型决定分类/优先级/默认工作组/默认分配策略/审批流程绑定 | 表单下拉 + 列表/详情展示 |
| `categoryId` | Long | 分类ID（`ticket_category.id`，分类为运行时动态维护的树形基础数据） | 下拉（`/ticket/category/web-options` 的 `categories`） |
| `priority` | `Priority` | 优先级（枚举，如 `HIGH`） | 下拉（`priorities`） |
| `status` | `Status` | 状态（枚举，如 `PENDING`） | 标签着色（`statuses`） |
| `assigneePersonId` / `assigneePersonName` | Long / String | 处理人；未指定时默认当前登录人 | 处理人姓名 |
| `contact` / `phone` | String | 联系人 / 联系电话；`phone` 标注 `@EncryptField` 加密存储 | 电话脱敏展示 |
| `feature` | Long | 特性位（如 `PINNED` 置顶），`BitMask` 枚举 | — |
| `flowInstanceId` | Long | 关联流程实例ID（`flow_instance.id`）；空表示未挂接审批流 | 详情展示流程进度 |
| `flowStatus` | String | 流程实例状态快照（RUNNING/APPROVED/REJECTED/CANCELLED）；跨服务快照，刻意保持 String 不依赖 flow 内部枚举 | 标签着色 |
| `handleWorkGroupId` | Long | 处理工作组ID（`flow_work_group.id`，由 flow 维护），空表示未分派到工作组 | 列表/详情展示 |
| `handleWorkGroupName` | String | 处理工作组名称快照 | 列表展示 |
| `sla` | `TicketSla` | SLA 档案（一对一，见 §3.2），由 `assemble` 批量回填进 `TicketDTO`；为 null 表示未匹配到配置、未启用 SLA | 列表/详情读 `record.sla.*` |

字典：`/ticket/ticket/web-options` 返回 `features` / `priorities` / `statuses` / `slaLevels`；分类不再来自枚举字典，改由 `/ticket/category/web-options` 返回 `categories`（`code` 为分类 ID）与 `statuses`，前端经 `cachedWebOptions` 缓存。

枚举代码值（大写业务码，非中文）：

- `Priority`：`LOW` 低 / `NORMAL` 普通 / `HIGH` 高 / `URGENT` 紧急
- `Status`：`PENDING` 待处理 / `PROCESSING` 处理中 / `APPROVING` 审批中（已提交审批流、等待结果） / `RESOLVED` 已解决 / `CLOSED` 已关闭
- `TicketSla.Level`：`NORMAL` 正常 / `WARN` 预警(70%) / `URGENT` 升级(90%) / `BREACH` 超时(100%) / `MET` 达标 / `MISSED` 未达标
- `Feature`：`PINNED(1L<<0)` 置顶（SLA 暂停不再使用特性位，见 `TicketSla.pausedAt`）

### 3.0 工单分类（TicketCategory）

`ticket_category` 为租户隔离的树形基础表，结构参考 `report_category`，由管理端运行时维护，不再使用枚举：

- `code` / `name` / `parentId` / `idPath` / `priority` / `status`：编码（租户内唯一）、名称、上级分类、祖先 id 链（分号包裹且含自身，如 `;1;2;`）、显示顺序、启停用；
- `Ticket.categoryId` / `TicketType.categoryId` / `TicketSlaConfig.categoryId` 均引用本表；引用时校验分类存在且为 `ENABLE`；
- 上级变更时后端校验防环（不能选自身或后代）并级联刷新子树 `idPath`；默认分类（`tenant_id=0`）为咨询 / 报障 / 需求 / 投诉，ID 1~4，初始化时与默认工单类型关联。

### 3.1 工单类型配置（TicketType）

`ticket_type` 为租户隔离配置表，用于维护比分类更细的业务类型，关键字段：

- `code` / `name` / `description` / `categoryId`：类型编码、名称、说明、归属分类 ID；
- `flowTemplateCode`：绑定的 flow 流程模板编码（优先存编码而非 ID，避免跨环境 ID 漂移）；
- `defaultPriority` / `defaultWorkGroupId` / `defaultWorkGroupName`：建单默认值；
- `defaultDispatchStrategy`：`MANUAL` 人工认领 / `LEAST_LOAD` 自动分配；
- `sort` / `status`：展示顺序与启停用。

建单时传 `typeId`，后端自动补全分类/优先级/工作组并写入 `typeName` 快照；若默认策略为 `LEAST_LOAD`，创建后直接自动分派。提交审批时若未传 `templateId`，后端按类型绑定的 `flowTemplateCode` 调用 `FlowTemplateApi#getByCode` 解析当前环境的模板 ID。

### 3.2 工单 SLA 档案（TicketSla）

`ticket_sla` 与 `ticket` **一对一**（唯一键 `tenant_id + ticket_id`），一个工单最多一条；无档案即表示未匹配到 SLA 配置。SLA 相关列已全部从 `ticket` 迁出，主档不再随每次流转更新 10 余个 SLA 列。

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `ticketId` | Long | 工单ID（`ticket.id`） |
| `configId` | Long | 命中并快照的配置ID（`ticket_sla_config.id`） |
| `level` | `TicketSla.Level` | 当前等级，扫描任务判定后写回 |
| `responseMinutes` / `resolveMinutes` | Integer | 创建时快照的响应 / 解决时限（分钟） |
| `warnPercent` / `escalatePercent` | Integer | 创建时快照的预警 / 升级阈值（百分比） |
| `startTime` | LocalDateTime | 计时起点（工单创建时刻） |
| `respondDeadline` / `resolveDeadline` | LocalDateTime | 首次响应 / 解决截止时间；暂停恢复时顺延 |
| `respondTime` / `resolveTime` | LocalDateTime | 首次响应 / 解决时间，用于达标判定与统计 |
| `pausedAt` / `pausedMillis` | LocalDateTime / Long | 暂停起点（**非空即暂停中**）/ 累计暂停毫秒 |

### 3.3 工单沟通记录（TicketCommunication）

`ticket_communication` 与 `ticket` **一对多**（索引 `tenant_id + ticket_id`），记录处理过程中客服与客户的沟通往来，供工单详情页以时间线展示：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `ticketId` | Long | 工单ID（`ticket.id`） |
| `type` | `Type` | 沟通方式：`PHONE` 电话 / `WECHAT` 微信 / `EMAIL` 邮件 / `SMS` 短信 / `IN_PERSON` 当面 / `OTHER` 其他 |
| `direction` | `Direction` | 方向：`IN` 客户发起 / `OUT` 客服发起 |
| `content` | String | 沟通内容（必填） |
| `contact` | String | 沟通对象（对方联系人） |
| `communicateTime` | LocalDateTime | 沟通发生时间；空表示录入即沟通，落库时取当前时间 |

我方录入人由基类 `creator/creatorId` 表达，不冗余 staff 字段；`createTime` 为录入时间，与 `communicateTime` 区分。

## 4. 接口契约（POST + JSON body）

全部 POST，路径前缀 `/ticket/ticket`（见 §1 说明）：

| 路径 | 说明 |
| --- | --- |
| `/ticket/ticket/web-options` | 字典（优先级/状态/特性位/SLA等级）；分类见 `/ticket/category/web-options` |
| `/ticket/ticket/page` | 分页 |
| `/ticket/ticket/list` | 列表（默认 `limit 200`，可带 `limitSize`） |
| `/ticket/ticket/detail` | 详情（`ListReq.id` 必填） |
| `/ticket/ticket/upsert` | 幂等新增/修改（带 `id` 更新、不带新增；写接口入参 `WebOperator operator` 由框架注入，不进请求体） |
| `/ticket/ticket/submit-approval` | 提交结单审批：发起 flow 流程实例，工单置 `APPROVING` 并记录 `flowInstanceId`/`flowStatus`（body `{id, templateId?, formData?}`；未传 `templateId` 时按工单类型绑定的流程编码解析） |
| `/ticket/ticket/cancel-approval` | 撤销审批：取消 flow 实例并恢复工单为 `PROCESSING`（body `{id}`） |
| `/ticket/ticket/flow-progress` | 查询关联流程实例进度（含审批任务流水，body `{id}`） |
| `/ticket/ticket/sync-flow-status` | 拉取 flow 最新状态并回写工单（LOCAL 无 MQ 时的手动同步入口，body `{id}`） |
| `/ticket/ticket/claim` | 认领：启用工作组成员认领未指派工单，回填处理人并置 `PROCESSING`（body `{id}`；成员由 flow `WorkGroupApi` 校验） |
| `/ticket/ticket/assign` | 分派/转派：指定处理人或处理工作组（body `{id, assigneePersonId?, assigneePersonName?, handleWorkGroupId?, handleWorkGroupName?}`） |
| `/ticket/ticket/auto-assign` | 自动分派：按策略从工作组中选择处理人（body `{id, handleWorkGroupId?, handleWorkGroupName?, strategy?}`；当前支持 `LEAST_LOAD`） |

工单分类资源（前缀 `/ticket/category`）：`/web-options` `/page` `/list` `/detail` `/tree` `/upsert`，运行时维护分类树；`/web-options` 的 `categories[].code` 为分类 ID。

**写操作统一走动作分发**：`TicketService#process(ProcessReq)` 按 `TicketProcessor.Action` 预加载工单并取对应 processor，所有动作在同一事务内执行；Controller 的写端点只把请求体转成 `ProcessReq` 并从 `ProcessResult` 取强类型结果。只读查询（`page/list/flowProgress`）仍直连 Service。

工单类型资源（前缀 `/ticket/type`）：`/web-options` `/page` `/list` `/detail` `/upsert`，维护归属分类 ID、默认处理组/分配策略与流程模板绑定。

SLA 配置资源（前缀 `/ticket/sla-config`）：`/page` `/list` `/detail` `/upsert`，按 `categoryId + priority` 配置响应/解决时限与 70%/90% 阈值。

沟通记录资源（前缀 `/ticket/communication`）：`/web-options` `/page` `/list` `/detail` `/upsert`；`web-options` 返回 `types`（沟通方式）与 `directions`（方向），列表按 `ticketId` 过滤，详情页据此展示沟通时间线。

> 项目未上线，DDL 只维护 `ticket.sql` 一份全量建表脚本，不出迁移 DDL。

## 5. 前端位置

- 接口封装：`apps/web-antd/src/api/ticket/{ticket,category,type,sla-config,communication}.ts`（类型 + 字典 + 函数），由 `apps/web-antd/src/api/ticket/index.ts` 与顶层 `src/api/index.ts` 聚合；分类下拉统一走 `getTicketCategoryOptions()`（`/ticket/category/web-options`），值为分类 ID。
- 页面：`apps/web-antd/src/views/ticket/ticket/{index,detail,upsert}.vue`（列表/详情/表单三件套）、`views/ticket/type/index.vue`（工单类型配置）与 `views/ticket/sla-config/index.vue`（SLA 配置）。新建时选择工单类型自动带出默认值；选择工作组时可选择「人工认领 / 自动分配（最少工单优先）」；列表对待认领工单提供「自动分配」按钮。
- 沟通记录不设独立菜单，集成在工单详情 `views/ticket/ticket/detail.vue`：按 `ticketId` 加载记录，以卡片时间线展示方式/方向/内容/对象/沟通时间/录入人，并提供「新增沟通」与「编辑」弹窗；字典经缓存的 `getTicketCommunicationTypeOptions()` / `getTicketCommunicationDirectionOptions()` 获取。
- 路由：`apps/web-antd/src/router/routes/modules/ticket.ts`（被 `routes/index.ts` 的 `import.meta.glob` 自动聚合，无需手动登记；生产菜单由后端 `/mine/resource` 动态下发）。
- 开发代理：`apps/web-antd/vite.config.ts` 已加 `'/api/ticket'` → `http://localhost:8097`。

## 6. 如何扩展本模块（新增子域 / 子表）

新增「处理记录」「附件」等子域时，**不要手写**，严格按以下顺序：

1. 读 `docs/vibe/skills/be/*.tpl`（Entity/Service/ServiceImpl/Controller/Mapper/BeanConverter/Event*/api.http）全部模板，以及 `docs/vibe/rules/be/zz-new-module.mdc` 编排。
2. 复制模板到 `io.zz.ticket.<子域>/`，替换 `Xxx/xxx`；有子表时额外加 `XxxItem`（子表实体用 `@SuperBuilder(toBuilder = true)`，外键 `xxxId`，继承 `UpsertEntity` 而非租户基类，详见模板注释）。
3. 建表脚本放 `server/src/test/resources/mysql/`，表名与 `@TableName` 一致，含全部基类字段；涉及存量结构变更必须另出 `ALTER TABLE`。
4. 自测脚本放 `server/src/test/resources/http/`。
5. 需要被其它服务调用时，在 `api/` 下新增 `@HttpExchange` 契约（参考 `zz-server-mdm/api` 的 `MdmOrgApi` 与 `zz-server-iam/api` 的 `AccountApi`），并在调用方 `pom.xml` 引入 `zz-ticket-api`。
6. 前端按 `docs/vibe/skills/fe/zz-fe-module` 复制 `api.ts.tpl` / `index.vue.tpl` / `detail.vue.tpl` / `upsert.vue.tpl`，替换占位符后落到 `src/api/ticket/` 与 `src/views/ticket/<子域>/`，并在 `src/api/ticket/index.ts` 补 `export *`，如需独立菜单在 `src/router/routes/modules/ticket.ts`（或新建模块文件）登记。

> **BeanConverter 约定**：一个 service 包只保留一个 `BeanConverter`。本模块所有 Entity → DTO 映射统一写在 `service/BeanConverter.java`，新增子域只往该文件加方法（每个方法带 `@BeanMapping(builder = @Builder(disableBuilder = true))`），不要按实体新建 `XxxBeanConverter`。

## 7. 工作流集成（嵌入 flow-server）

工单的「解决/关闭」等关键状态变更**由 flow-server 的审批流驱动**，而非工单自身直接流转。整体采用「复用现有 flow-server + 状态由审批流驱动」方案。

### 7.1 架构与数据流
- **flow-server** 是独立 Flowable 流程引擎（`io-zz-be/zz-server-flow`，端口 8094）。为避免 Flowable 的 `SqlSessionFactory` 与 MyBatis-Plus 冲突，流程引擎独立部署，工单不内嵌引擎。
- 新增 **`zz-flow-api`**（`zz-server-flow/api`）对外契约模块：`FlowInstanceApi`（`@HttpExchange("lb://flow-server/instance")`）提供 `start` / `cancel` / `detail`，供 ticket 跨服务调用发起/撤销/查询审批流（与 `zz-server-mdm/api` 的 `MdmOrgApi` 同构）。
- ticket 的 `server/pom.xml` 引入 `zz-flow-api`；`IoTicketApplication` 的 `@ImportHttpServices(basePackages="io.zz")` 自动扫描该契约生成本地 HTTP 客户端（依赖静态服务列表 `flow-server` → `127.0.0.1:8094`）。
- **状态驱动**：工单处于 `PROCESSING` 且未挂接流程时，可「提交结单审批」→ ticket 调用 `flow.start` 创建实例，工单置 `APPROVING` 并记录 `flowInstanceId`/`flowStatus`；flow 审批终态经对外事件回写工单：
  - `APPROVED` → 工单 `RESOLVED`
  - `REJECTED` / `CANCELLED` → 工单 `PROCESSING`
- **终态回写（事件）**：flow-server `InstanceServiceImpl.finish()` 在实例达终态时发出对外事件 `TicketFlowEventCode.FLOW_INSTANCE_FINISHED`（payload 仅 `instanceId` + `status`）；ticket `FlowInstanceFinishedHandler` 订阅（事件码 `FlowInstanceFinishedEventCode`，`getServerName()=flow-server`）后以 `WebOperator.SYS` 分发 `APPLY_FLOW_RESULT` 动作，由 `ApplyFlowResultProcessor` 按 `flowInstanceId` 反查工单并回写状态。
  - 事件路由按 `(source serverName, eventName)` 配对，与 flow 订阅 iam 事件的 `IamEventCode` 同构。
  - **LOCAL 模式无 MQ，跨服务事件不跨 JVM**：仅作占位，真正投递需 `event-supplier=ROCKETMQ`（flow README 已说明）。为本地可验证，ticket 额外提供 `/sync-flow-status` 手动回写。

### 7.2 关键字段 / 状态
- 新增 `Ticket.flowInstanceId`（Long，关联 `flow_instance.id`）、`Ticket.flowStatus`（String，快照：RUNNING/APPROVED/REJECTED/CANCELLED）。
- 新增 `Ticket.Status.APPROVING`（审批中）；web-options 与前端状态下拉自动包含。
- 建表：`ticket.sql` 已含两列 + `idx_tenant_flow`。

### 7.3 接口（新增，路径前缀 `/ticket/ticket`）
| 路径 | 说明 |
| --- | --- |
| `/submit-approval` | 提交结单审批（发起 flow 实例；body `{id, templateId, formData?}`，`WebOperator` 框架注入） |
| `/cancel-approval` | 撤销审批（取消 flow 实例并恢复 `PROCESSING`；body `{id}`） |
| `/flow-progress` | 查询关联流程实例进度（含审批任务流水；body `{id}`） |
| `/sync-flow-status` | 拉取 flow 最新状态并回写工单（LOCAL 无 MQ 的手动同步；body `{id}`） |

### 7.4 前端
- `apps/web-antd/src/api/ticket/ticket.ts`：新增 `FlowInstanceResult` / `FlowTaskResult` 类型与 `submitTicketApprovalApi` / `cancelTicketApprovalApi` / `getTicketFlowProgressApi` / `syncTicketFlowStatusApi`。
- `apps/web-antd/src/views/ticket/ticket/detail.vue`：详情页新增「审批流进度」区块（状态标签 + 任务流水卡片），以及「提交结单审批 / 撤销审批 / 刷新审批状态」操作（弹窗填流程模板ID）。

### 7.5 扩展约定
- **新增审批流模板**：在 flow-server 后台发布模板后，在「工单类型」中配置 `flowTemplateCode`。提交审批时 ticket 调用 `FlowTemplateApi#getByCode` 解析当前环境的 `templateId`；未关联工单类型或未绑定流程编码时仍可在审批弹窗手工填写 `templateId` 作为兜底。
- **多流程/复杂网关**：flow 已支持会签、或签、依次、条件分支、超时自动处理、无审批人公共待办、抄送；工单只需在 `submitApproval` 前组装好 `formData` 与 `templateId`，其余交给 flow。

## 8. 工作组与派单（处理工作组）

工单与流程共用 flow-server 的「工作组（用户组）」主档，ticket 不再自建班组表。组既用于流程设计器审批人规则，也用于工单派单/认领；成员为多对多，支持一人多组。

### 8.1 数据模型
- 组与成员统一由 flow 维护：`flow_work_group` / `flow_work_group_member`，管理端 `/flow/work-group/**`（`web-options / page / list / detail / upsert / stat`），成员全量覆盖。
- `ticket.handle_work_group_id` / `handle_work_group_name` 仅存 flow 工作组 ID 与名称快照；不复制成员表，避免双写不一致。
- 组主档沿用 flow 的设计：与 iam 组织/角色解耦（iam `orgId` 一人一主部门、`Role` 为权限角色，均不适合表达一人多组）。

### 8.2 派单 / 认领
| 场景 | 写入 | 状态 |
| --- | --- | --- |
| 直接指派到人 | `assigneePersonId` | `PROCESSING` |
| 派到工作组待认领 | `handleWorkGroupId`，`assigneePersonId` 为空 | `PENDING` |
| 派到工作组且指定人 | `handleWorkGroupId` + `assigneePersonId` | `PROCESSING` |

- `CLAIM`（`ClaimTicketProcessor`）：调用 `WorkGroupApi.memberUserIds` 校验当前用户属于**启用状态**工作组 → 回填处理人，`PENDING → PROCESSING`；flow 不可用 / 组不存在 / 已禁用 / 非成员一律拒绝，不降级放行。
- `ASSIGN`（`AssignTicketProcessor`）：可指定人 / 工作组 / 两者；仅派到工作组时用 `LambdaUpdateWrapper` 显式清空处理人并置 `PENDING`。
- `AUTO_ASSIGN`（`AutoAssignTicketProcessor`）：按策略从启用工作组中选人并直接置 `PROCESSING`。当前支持 `LEAST_LOAD`（统计组内成员 `PENDING/PROCESSING/APPROVING` 工单数，最少者胜出；并列按组成员顺序）。仅处理未指派处理人的非终态工单，已有处理人请用 `ASSIGN` 转派；Redis 锁在 processor 外层，选人与 `assignee_person_id is null` 条件更新复用 `AbstractTicketProcessor#doAutoAssign`（建单时按类型自动分派共用）。
- 新建工单时若传了 `handleWorkGroupId` 且未传 `assigneePersonId`，不再默认当前登录人为处理人，保持待认领/可自动分派。
- 提交审批沿用 `PROCESSING → APPROVING`，工作组不进入审批链（flow 组织/角色候选组未开放）。

### 8.3 跨服务契约
- `io.zz.flow.api.WorkGroupApi` → `POST lb://flow-server/work-group/member-person-ids`；flow 侧 `WorkGroupController#memberPersonIds` 复用 `WorkGroupService.memberPersonIds`（只取 ENABLE 组并去重）。
- `WorkGroupApi#members` → `POST lb://flow-server/work-group/members`，返回启用组成员 `groupId/userId/userName`，供自动分派回填处理人姓名。
- ticket 已通过 `FlowInstanceApi` 依赖 flow；`IoTicketApplication` 的 `@ImportHttpServices(basePackages = {"io.zz"})` 自动注册该契约，无需额外配置。

### 8.4 前端
- 工作组维护复用 flow 页面 `views/flow/template/group/{index,upsert}.vue`（路由 `/flow/template/group`）与 `api/flow/work-group.ts`。
- 工单 `views/ticket/ticket/upsert.vue` 通过 `getWorkGroupListApi({ status: 'ENABLE' })` 取下拉；`index.vue` 展示处理工作组列 + 待认领「认领」按钮。
- ticket 域不再有 `/ticket-group` 路由与 `api/ticket/group.ts`。

### 8.5 SQL
- `ticket.sql` 维护 `ticket` / `ticket_sla` / `ticket_type` / `ticket_sla_config` / `ticket_communication` 五张表（另有 `ticket_category` 基础表），工单有 `idx_tenant_type` / `idx_tenant_work_group` / `idx_tenant_biz`（`tenant_id, biz_type, biz_no`，用于按来源业务反查工单），SLA 档案有唯一键 `uk_tenant_ticket` 与 `idx_tenant_level_deadline`（`tenant_id, level, resolve_deadline`，供扫描任务筛选），沟通记录有 `idx_tenant_ticket`（`tenant_id, ticket_id`，供详情页按工单取记录）；工作组两张表在 flow 的 `flow.sql` 中维护。

## 9. 本地验证

```shell
# 构建（含上游依赖）
cd io-zz-be && ./build-modules.sh ticket
# 启动（本地 profile）
cd io-zz-be && ./run-modules.sh ticket
# 接口自测：用 IDEA / VS Code 打开 server/src/test/resources/http/ticket.http（已内置 @host）
```

编译基线：`mvn -o -q -pl zz-server-ticket/server -am compile` 通过；前端 `pnpm dev` 后访问 `http://localhost:5666/#/ticket`。

## 10. SLA 服务质量

### 10.1 口径
- 两个时钟：**首次响应**（创建/派单 → `claim` 或 `assign` 到人）与**解决**（创建 → `RESOLVED/CLOSED`）。
- 按 `categoryId + priority` 匹配 `ticket_sla_config`；创建时把时限与阈值快照到工单，后续改配置不影响存量。
- 阈值：`slaWarnPercent`(默认70) → `WARN`，`slaEscalatePercent`(默认90) → `URGENT`，到点 → `BREACH`；终态时写 `MET/MISSED`。
- `APPROVING` 与人工挂起通过 `TicketSla.pausedAt` 非空标记暂停计时，恢复时顺延未完成的截止时间并累加 `pausedMillis`，不改 `Status` 状态机。

### 10.2 链路
1. `CreateTicketProcessor` 调 `TicketSlaService.init` 构造档案，随主档经 `TicketService#upsert` 落库（服务回填 `ticketId`）；`TicketSlaService.Action.RESPOND/PAUSE/RESUME/RESOLVE` 由 `AbstractTicketProcessor#upsertTicket` 收集为 `slaActions`，经 `TicketService#upsert` 调 `TicketSlaService#upsert`——计时动作在写库前执行并一次落库。工单主档 / 沟通记录 / SLA 的所有写入（建单、状态流转、`TicketSlaJob` 等级回写）都收敛在 `TicketService#upsert`，不再有 processor 直写 mapper。
2. `TicketSlaJob`（`@JobWatcher`，60 秒，Redis 分布式锁）逐租户两段扫描：先按 `ticket_sla` 的等级/截止时间筛候选（`limit` 500，按 `resolve_deadline` 升序），再按 id 批量取 `ticket` 剔除终态，等价 join 且无需自定义 SQL；`evaluate` 只在等级变化时更新 `ticket_sla.level`，等级相同不重复回写（幂等）。不发送等级变更事件，也不触发通知。
3. 列表/详情直接展示 SLA 等级与截止时间，达标判定由扫描任务写回 `ticket_sla.level`，`/ticket/sla-config` 维护配置；不再提供聚合统计端点。

### 10.3 关键文件
- 配置：`entity/TicketSlaConfig`、`dao/TicketSlaConfigMapper`、`service/TicketSlaConfigService`、`controller/TicketSlaConfigController`。
- 档案：`entity/TicketSla`（一对一）、`dao/TicketSlaMapper`。
- 计时：`service/TicketSlaService`、`service/impl/TicketSlaServiceImpl`。
- 扫描：`job/TicketSlaJob`（`IoTicketApplication` 已加 `@EnableScheduling`）。
- 跨服务：ticket `pom.xml` 依赖 `zz-flow-api`（WorkGroupApi，用于认领/分派/自动分派的组成员校验）；SLA 等级变更不通知、不依赖消息中心。
