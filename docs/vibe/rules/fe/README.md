# 前端规则（io-zz-fe）—— 清单与关联关系

真源：`io-zz-fe/AGENT.md`（单文件内联规则，共 9 章）+ 本目录沉淀的通用规则 `*.mdc`（从既有代码提炼，已与 AGENT.md 对齐）。

## 0. 本目录已沉淀的通用规则

| 规则文件 | 主题 | 对齐的 AGENT.md 章节 | `alwaysApply` |
| --- | --- | --- | --- |
| `zz-fe-core.mdc` | 工程上下文 / 目录组织（含**通用组件目录 `src/components/`，用到先查**：`async-export/AsyncExportButton` 异步导出、`list-page/*`、`uploader/*`）/ 导入与展示铁律 | §1、§2、§7 | true |
| `zz-fe-api.mdc` | 接口封装（POST+JSON、函数命名、类型体系、web-options、信封剥离、审计字段不回传、空值过滤） | §6 | false |
| `zz-fe-page.mdc` | 列表页统一布局（`QueryCard` + `TableCard` 两卡片）、`#actions` 内异步导出按钮、三种形态、分页与抽屉编排 | §3、§7 | false |
| `zz-fe-detail-form.mdc` | 详情分组展示、表单 props/emit/校验/候选加载 | §4、§5 | false |

> 这些 `*.mdc` 是从 `src/views/system/iam/{user,role}`、`src/views/mdm/org/post`、`src/views/ecs/**` 与 `src/views/report/**`（列表页统一布局）、`src/components/list-page/{QueryCard,TableCard}.vue`、`src/api/{request,common}.ts`、`src/api/mdm/org.ts` 等既有实现中提炼的**通用**模式；域特有细节（agent/flow 域、左右分栏/树表变体）仍以 `io-zz-fe/AGENT.md` §8/§9 与参照文件为准。

## 1. Agent 关联链路

| 角色 | 文件 | 说明 |
| --- | --- | --- |
| 全局导航 | `/agent.md` | 只定义项目路径，指向子项目入口 |
| **唯一入口（= 规则载体）** | `io-zz-fe/AGENT.md` | 前端没有独立规则文件，规范直接内联在本文件 §1–§9 |
| 工具适配 | 无 | `io-zz-fe` 下没有 `CLAUDE.md` / `.cursor/` / `.vibe/`；任何 AI 工具读 `AGENT.md` 即等价于全量加载规则 |

因此前端的加载语义等价于**全量常驻**（`alwaysApply: true`）：文件已 24 KB 量级，继续膨胀会挤占上下文预算，这是后续拆分的直接动因（见 §4）。

## 2. 章节 → 主题映射

| 章节 | 行号 | 主题 | 关键约束（摘要） | 适用场景 |
| --- | --- | --- | --- | --- |
| §1 工程上下文 | L15 | 技术栈与取数入口 | `apps/web-antd` + Vue 3 `<script setup>` + AntD Vue 4 + Vben 5；接口一律 POST + JSON；`#/` → `src/`；接口定义看 `v3/api-docs`（infra :8091 / iam :8092 / agent :8093） | 任何前端任务 |
| §2 目录与文件组织 | L23 | 文件落位 | `src/api/<域>/<模块>.ts` 单模块聚合、`views/<域>/<模块>/{index,detail,upsert}.vue`；只从 `#/api` 顶层 barrel 取类型/函数；**通用组件先查 `src/components/`（`async-export/AsyncExportButton.vue` 异步导出 / `uploader/BackendUploader.vue` 通用文件 / `uploader/CropBackendUploader.vue` 图片上传）** | 新建模块、调整目录、找通用组件 |
| §3 页面形态 | L47 | `index.vue` 三种形态 | **查询与表格拆两卡片**（`QueryCard` + `TableCard`，`#actions`/`#extra`/`#tip`）；异步导出按钮放 `#actions` 并用 `AsyncExportButton`；简单列表（`Page` 无 title）、左右分栏（user）、树表 + 多抽屉（role）；后端分页、`showSizeChanger`、`共 N 条` | 写列表页 |
| §4 详情展示 | L106 | `detail.vue` | `defineProps<{ id?: number }>` + `watch(immediate)` 自加载；分组色条 + 虚线分隔 + 信息块网格，**不用 Descriptions**；不展示 ID/租户 | 写详情抽屉 |
| §5 表单规范 | L142 | `upsert.vue` | `emit cancel/success`，父级负责关闭/刷新；`label-col 5 / wrapper-col 19`；编辑态业务标识字段禁用；候选数据 `Promise.all` 并发 + 独立 try/catch | 写新增/修改表单 |
| §6 API 风格 | L156 | `src/api/**` 封装 | §6.1 URL/函数命名（`getXxxPageApi`…）、§6.2 类型体系（`BaseDTO`/`PageParams`）、§6.3 `web-options` + `cachedWebOptions`、§6.4 审计字段不回传 + 关联覆盖语义、§6.5 空值过滤、§6.6 信封 `{code,msg,data}` 与 `data` 已剥离 | 写接口封装/字典 |
| §7 近期统一约定 | L216 | 全局兜底 | `<Page>` 不带 title、**列表页两卡片布局**、详情不用表格线框、不展示内部编号、行内操作 `type="link"`、**参照文件优先级**（ecs/report 列表 → post → user → role） | 新页面开工前 |
| §8 Agent 模块后端 API | L226 | agent-server 对接 | 契约不固化，实时查 `:8093/v3/api-docs`；rag/knowledge 三级从属、collection/document 语义、上传走 `BackendUploader` | 写 `views/agent/**` |
| §9 流程业务域（flow） | L247 | flow-server 对接 | `/api/flow` → `:8094`；发起/我的/待办三态语义（`mine`/`assigneeId`/`applicantId`）、`bpmnXml` 设计产物、审批人 UEL 解析链路 | 写 `views/flow/**` |

## 3. 与后端规则的耦合点（跨端同步项）

前端规则中有若干条目**由后端行为决定**，后端规则变更时必须反向检查前端：

| 前端条目 | 依赖的后端规则 | 同步要求 |
| --- | --- | --- |
| §6.6 信封 `code` / `data` 剥离 | `io-zz-be` 统一返回值（`ResultCode` 成功码 `0000200`） | 成功码或信封结构变更需同步 |
| §6.4 关联覆盖语义、§6.5 空值过滤 | `zz-service-event`（upsert 语义）、`zz-web-api`（参数校验） | 校验策略变更需同步 |
| §6.4 不传审计字段 | `zz-web-api`（`WebOperator` 由登录上下文注入） | 操作人注入方式变更需同步 |
| §8 知识域 topK/阈值迁移、skill 关联 | `io-zz-be` §6 agent 模块约定（`agent_skill`/`agent_tool`） | 模型字段落 JSON 的约定变更需同步 |
| §9 部门主管 / `updateNullFields` | `io-zz-be` §7.1 显式置空、§7.2 树查询 `rootId + direction` | 契约变更需同步 |

## 4. 拆分建议（未执行，供后续演进）

若要把前端规则拆成与后端同构的独立文件（`docs/vibe/rules/fe/*.mdc`），建议按下列边界切分，并在拆分后把 `AGENT.md` 收敛为「铁律 + 索引」：

| 建议规则 | 来源章节 | `alwaysApply` 建议 |
| --- | --- | --- |
| `zz-fe-core` | §1、§2、§6.2 | true |
| `zz-fe-page` | §3、§7 | false |
| `zz-fe-detail-form` | §4、§5 | false |
| `zz-fe-api` | §6.1、§6.3–§6.6 | false |
| `zz-fe-agent-domain` | §8 | false |
| `zz-fe-flow-domain` | §9 | false |

拆分前置条件：`io-zz-fe` 需要先把规则落到 `docs/vibe/rules/fe/` 并确认工具加载该目录（或补工具适配入口指向它）。拆分属于策略性变更，需补 ADR。

## 5. 维护规则

1. 新增前端约定时，优先判断能否并入现有章节，避免继续增加章节数。
2. 任何前端约定若由后端契约驱动，必须在 §3 耦合表中登记，避免单边改动。
3. 改动章节编号/行号后，同步本文件 §2 表格。
