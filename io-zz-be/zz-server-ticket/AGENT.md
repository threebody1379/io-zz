# 工单系统模块（zz-server-ticket）—— AI 必读

本文件是 **工单系统（Ticket）模块** 的局部规范入口，面向 CodeBuddy / Cursor / Claude Code 等 AI 编程工具。
全局铁律以 `io-zz-be/AGENT.md`（§2 铁律、§3 规范索引）与 `docs/vibe/skills/be/*` 模板为准，**本文件只补充工单域特有的模型与路径，不覆盖全局规则**。

## 1. 模块定位

承接企业内部的「工单 / 报障 / 需求 / 投诉」类事务的建单、流转与统计。当前版本为**初始化骨架**：落地了一个完整的工单主档（单表）域作为架构范例，并已**嵌入工作流**——工单的解决/关闭等关键状态由 `flow-server`（Flowable）审批流驱动（详见 §7）。后续子能力（处理记录、SLA、附件、工单分类表等）按 §6 扩展。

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
            ├── entity/Ticket.java        # 主档 + Feature/Priority/Status/Category 枚举
            ├── dao/TicketMapper.java
            ├── service/TicketService.java # ListReq/PageReq/StatReq/UpsertReq/UpsertDTO/TicketDTO（静态内部类）
            ├── service/BeanConverter.java
            ├── service/impl/TicketServiceImpl.java
            ├── controller/TicketController.java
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
        └── http/ticket.http              # 接口自测
```

## 3. 领域模型：工单（Ticket）

工单主档为**需租户隔离**的主表（`tenant_id` 必填），字段与后端枚举一一对应：

| 字段 | 类型 | 说明 | 前端 |
| --- | --- | --- | --- |
| `id` | Long | 主键 | 不展示 |
| `code` | String | 工单编号，按租户唯一；**创建后不可修改** | 编辑态禁用 |
| `title` | String | 标题 | 必填 |
| `content` | String | 内容/描述 | 多行文本 |
| `category` | `Category` | 分类（枚举，枚举名即存储值，如 `FAULT`） | 下拉（web-options `categories`） |
| `priority` | `Priority` | 优先级（枚举，如 `HIGH`） | 下拉（`priorities`） |
| `status` | `Status` | 状态（枚举，如 `PENDING`） | 标签着色（`statuses`） |
| `assigneeId` / `assigneeName` | Long / String | 处理人；未指定时默认当前登录人 | 处理人姓名 |
| `contact` / `phone` | String | 联系人 / 联系电话；`phone` 标注 `@EncryptField` 加密存储 | 电话脱敏展示 |
| `feature` | Long | 特性位（如 `PINNED` 置顶），`BitMask` 枚举 | — |
| `flowInstanceId` | Long | 关联流程实例ID（`flow_instance.id`）；空表示未挂接审批流 | 详情展示流程进度 |
| `flowStatus` | String | 流程实例状态快照（RUNNING/APPROVED/REJECTED/CANCELLED）；跨服务快照，刻意保持 String 不依赖 flow 内部枚举 | 标签着色 |
| `handleGroupId` | Long | 处理班组ID（`ticket_group.id`），空表示未分派到班组 | 列表/详情展示 |
| `handleGroupName` | String | 处理班组名称快照 | 列表展示 |

字典（`/ticket/ticket/web-options` 返回 `WebOptionGroup`）：`features` / `priorities` / `statuses` / `categories` 四组，前端经 `cachedWebOptions` 缓存 + 内置兜底取数。

枚举代码值（大写业务码，非中文）：

- `Category`：`CONSULT` 咨询 / `FAULT` 报障 / `DEMAND` 需求 / `COMPLAINT` 投诉
- `Priority`：`LOW` 低 / `NORMAL` 普通 / `HIGH` 高 / `URGENT` 紧急
- `Status`：`PENDING` 待处理 / `PROCESSING` 处理中 / `APPROVING` 审批中（已提交审批流、等待结果） / `RESOLVED` 已解决 / `CLOSED` 已关闭
- `Feature`：`PINNED(1L<<0)` 置顶

## 4. 接口契约（POST + JSON body）

全部 POST，路径前缀 `/ticket/ticket`（见 §1 说明）：

| 路径 | 说明 |
| --- | --- |
| `/ticket/ticket/web-options` | 字典（分类/优先级/状态/特性位） |
| `/ticket/ticket/page` | 分页 |
| `/ticket/ticket/list` | 列表（默认 `limit 200`，可带 `limitSize`） |
| `/ticket/ticket/detail` | 详情（`ListReq.id` 必填） |
| `/ticket/ticket/upsert` | 幂等新增/修改（带 `id` 更新、不带新增；写接口入参 `WebOperator operator` 由框架注入，不进请求体） |
| `/ticket/ticket/stat` | 聚合统计（`SimpleStatHelper`，只读、不发事件、不带操作人） |
| `/ticket/ticket/submit-approval` | 提交结单审批：发起 flow 流程实例，工单置 `APPROVING` 并记录 `flowInstanceId`/`flowStatus`（body `{id, templateId, formData?}`） |
| `/ticket/ticket/cancel-approval` | 撤销审批：取消 flow 实例并恢复工单为 `PROCESSING`（body `{id}`） |
| `/ticket/ticket/flow-progress` | 查询关联流程实例进度（含审批任务流水，body `{id}`） |
| `/ticket/ticket/sync-flow-status` | 拉取 flow 最新状态并回写工单（LOCAL 无 MQ 时的手动同步入口，body `{id}`） |
| `/ticket/ticket/claim` | 认领：班组成员认领未指派工单，回填处理人并置 `PROCESSING`（body `{id}`） |
| `/ticket/ticket/assign` | 分派/转派：指定处理人或处理班组（body `{id, assigneeId?, assigneeName?, handleGroupId?, handleGroupName?}`） |

> 项目未上线，DDL 只维护 `ticket.sql` 一份全量建表脚本，不出迁移 DDL。

## 5. 前端位置

- 接口封装：`apps/web-antd/src/api/ticket/ticket.ts`（类型 + 字典 + 函数），由 `apps/web-antd/src/api/ticket/index.ts` 与顶层 `src/api/index.ts` 聚合。
- 页面：`apps/web-antd/src/views/ticket/ticket/{index,detail,upsert}.vue`（列表/详情/表单三件套，遵循 `docs/vibe/skills/fe/zz-fe-module`）。
- 路由：`apps/web-antd/src/router/routes/modules/ticket.ts`（被 `routes/index.ts` 的 `import.meta.glob` 自动聚合，无需手动登记；生产菜单由后端 `/mine/resource` 动态下发）。
- 开发代理：`apps/web-antd/vite.config.ts` 已加 `'/api/ticket'` → `http://localhost:8097`。

## 6. 如何扩展本模块（新增子域 / 子表）

新增「处理记录」「附件」或独立的「工单分类表」时，**不要手写**，严格按以下顺序：

1. 读 `docs/vibe/skills/be/*.tpl`（Entity/Service/ServiceImpl/Controller/Mapper/BeanConverter/Event*/api.http）全部模板，以及 `docs/vibe/rules/be/zz-new-module.mdc` 编排。
2. 复制模板到 `io.zz.ticket.<子域>/`，替换 `Xxx/xxx`；有子表时额外加 `XxxItem`（子表实体用 `@SuperBuilder(toBuilder = true)`，外键 `xxxId`，继承 `UpsertEntity` 而非租户基类，详见模板注释）。
3. 建表脚本放 `server/src/test/resources/mysql/`，表名与 `@TableName` 一致，含全部基类字段；涉及存量结构变更必须另出 `ALTER TABLE`。
4. 自测脚本放 `server/src/test/resources/http/`。
5. 需要被其它服务调用时，在 `api/` 下新增 `@HttpExchange` 契约（参考 `zz-server-uc/api` 的 `OrgApi`/`UserApi`），并在调用方 `pom.xml` 引入 `zz-ticket-api`。
6. 前端按 `docs/vibe/skills/fe/zz-fe-module` 复制 `api.ts.tpl` / `index.vue.tpl` / `detail.vue.tpl` / `upsert.vue.tpl`，替换占位符后落到 `src/api/ticket/` 与 `src/views/ticket/<子域>/`，并在 `src/api/ticket/index.ts` 补 `export *`，如需独立菜单在 `src/router/routes/modules/ticket.ts`（或新建模块文件）登记。

## 7. 工作流集成（嵌入 flow-server）

工单的「解决/关闭」等关键状态变更**由 flow-server 的审批流驱动**，而非工单自身直接流转。整体采用「复用现有 flow-server + 状态由审批流驱动」方案。

### 7.1 架构与数据流
- **flow-server** 是独立 Flowable 流程引擎（`io-zz-be/zz-server-flow`，端口 8094）。为避免 Flowable 的 `SqlSessionFactory` 与 MyBatis-Plus 冲突，流程引擎独立部署，工单不内嵌引擎。
- 新增 **`zz-flow-api`**（`zz-server-flow/api`）对外契约模块：`FlowInstanceApi`（`@HttpExchange("lb://flow-server/instance")`）提供 `start` / `cancel` / `detail`，供 ticket 跨服务调用发起/撤销/查询审批流（与 `zz-server-uc/api` 的 `OrgApi` 同构）。
- ticket 的 `server/pom.xml` 引入 `zz-flow-api`；`IoTicketApplication` 的 `@ImportHttpServices(basePackages="io.zz")` 自动扫描该契约生成本地 HTTP 客户端（依赖静态服务列表 `flow-server` → `127.0.0.1:8094`）。
- **状态驱动**：工单处于 `PROCESSING` 且未挂接流程时，可「提交结单审批」→ ticket 调用 `flow.start` 创建实例，工单置 `APPROVING` 并记录 `flowInstanceId`/`flowStatus`；flow 审批终态经对外事件回写工单：
  - `APPROVED` → 工单 `RESOLVED`
  - `REJECTED` / `CANCELLED` → 工单 `PROCESSING`
- **终态回写（事件）**：flow-server `InstanceServiceImpl.finish()` 在实例达终态时发出对外事件 `TicketFlowEventCode.FLOW_INSTANCE_FINISHED`（payload 仅 `instanceId` + `status`）；ticket `FlowInstanceFinishedHandler` 订阅（事件码 `FlowInstanceFinishedEventCode`，`getServerName()=flow-server`）后按 `flowInstanceId` 反查工单并回写状态。
  - 事件路由按 `(source serverName, eventName)` 配对，与 flow 订阅 uc 事件的 `UcEventCode` 同构。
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
- **新增审批流模板**：在 flow-server 后台发布模板后，由工单「分类/类型」配置映射到 `templateId`（当前前端弹窗手动填，生产应改为按分类自动选模板 + 可选 `startable` 列表）。
- **多流程/复杂网关**：flow 已支持会签、或签、依次、条件分支、超时自动处理、无审批人公共待办、抄送；工单只需在 `submitApproval` 前组装好 `formData` 与 `templateId`，其余交给 flow。

## 8. 班组与派单（处理班组）

工单支持「处理班组」这一分派维度，与「处理人」解耦：支持一人多组、派到组再认领。

### 8.1 数据模型
- `ticket_group`（班组主档，租户隔离）：`code/name/orgId(可选，uc 部门归属)/orgName/status(ENABLE/DISABLE)`。
- `ticket_group_item`（成员关联表，多对多）：`groupId/userId/userName(快照)`；不建 `tenant_id`，由父表隔离。
- `ticket` 增加 `handle_group_id` / `handle_group_name`（快照）。
- **为什么自建班组而非引用 uc Org**：uc 用户只有单值 `orgId`（一人一主部门），无法表达"一人多班组"；`Role` 是权限角色，不适合当班组。因此班组成员用关联表维护，天然多对多。

### 8.2 派单 / 认领
| 场景 | 写入 | 状态 |
| --- | --- | --- |
| 直接指派到人 | `assigneeId` | `PROCESSING` |
| 派到班组待认领 | `handleGroupId`，`assigneeId` 为空 | `PENDING` |
| 派到班组且指定人 | `handleGroupId` + `assigneeId` | `PROCESSING` |

- `claim`：校验当前用户在 `ticket_group_item` 内 → 回填处理人，`PENDING → PROCESSING`。
- `assign`：可指定人 / 班组 / 两者；仅派到班组时用 `LambdaUpdateWrapper` 显式清空处理人并置 `PENDING`。
- 提交审批沿用 `PROCESSING → APPROVING`，班组不进入审批链（flow 组织/角色候选组未开放）。

### 8.3 接口（ticket 服务域）
- 班组资源 `/ticket/group/**`：`web-options / page / list / detail / upsert / stat`；`upsert` 的成员为**全量覆盖**（`items` 传 null 不改、空数组清空、集合替换）。
- 工单动作 `/ticket/ticket/claim`、`/ticket/ticket/assign`。

### 8.4 前端
- `api/ticket/group.ts`；`views/ticket/group/{index,upsert}.vue`（成员多选远程搜用户，`getUserPageApi`）。
- 工单 `upsert.vue` 选处理班组、`index.vue` 展示处理班组列 + 待认领「认领」按钮。
- 路由 `/ticket-group`（`router/routes/modules/ticket.ts`）。

### 8.5 SQL
- DDL 只有 `ticket.sql`：`ticket` / `ticket_group` / `ticket_group_item` 三表，含流程与班组字段及索引。

## 9. 本地验证

```shell
# 构建（含上游依赖）
cd io-zz-be && ./build-modules.sh ticket
# 启动（本地 profile）
cd io-zz-be && ./run-modules.sh ticket
# 接口自测：用 IDEA / VS Code 打开 server/src/test/resources/http/ticket.http（已内置 @host）
```

编译基线：`mvn -o -q -pl zz-server-ticket/server -am compile` 通过；前端 `pnpm dev` 后访问 `http://localhost:5666/#/ticket`。
