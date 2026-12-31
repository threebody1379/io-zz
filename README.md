# io-zz

> **以 AI 智能体（Agent）为核心的企业级开源框架**：前后端分离 monorepo，内置 Agent 编排引擎、Tool / MCP / Skill 工具生态与 RAG 知识库；同时提供电商、工单、报表等完整业务模块与开箱即用的后台管理系统。

**io-zz** 是一套面向企业应用的 **AI Agent 开发平台 + 工程脚手架**。后端基于 **Java 25 + Spring Boot 4.1** 多模块架构，前端基于 **Vue 3 + Vben Admin 5**，移动应用基于 **Expo + React Native + TypeScript**。你可以用它：

- **直接构建智能体应用**：用 DSL 编排 ReAct / Flow / Supervisor 等 9 种 Agent 形态，接入自有工具、MCP 服务与 RAG 知识库；
- **直接使用业务模块**：电商（商品 / 订单 / 支付 / 仓储物流）、工单（建单 / SLA / 分派 / 审批）、报表（数据集 / 设计器 / 大屏）开箱即用；
- **复用企业后台底座**：RBAC 权限、租户隔离、OSS / 邮件 / 短信 / 消息中心等通用能力；
- **保持工程一致性**：统一分层规范、代码模板与 AI 编程上下文资产（Agent → Rules → Skills），让团队与 AI 编程工具协作有章可循。

## AI 智能体平台（核心能力）

平台能力集中在后端 `zz-server-agent`（默认端口 `8093`），基于 **Spring AI**（OpenAI 兼容协议，默认阿里云百炼 DashScope `qwen-plus`）与 **Qdrant** 向量库实现。

### 1. Agent 编排引擎（9 种形态）

Agent 以 DSL 定义（`agent` 表，JSON config），按类型绑定工厂与配置类，支持嵌套组合、条件路由与流式对话：

| 形态 | 枚举值 | 说明 |
| --- | --- | --- |
| ReAct | `REACT` | 推理 + 工具调用循环，最常见的叶子 Agent |
| 顺序 | `SEQUENTIAL` | 多个 Agent 按序传递执行 |
| 流程 | `FLOW` | 分支路由（关键词 / Spring EL 表达式 / LLM 语义匹配），支持 `children` 嵌套与默认分支 |
| 并行 | `PARALLEL` | 多 Agent 并行执行并汇聚 |
| 路由 | `LLM_ROUTING` | 由大模型选择下一步执行的 Agent |
| 主管 | `SUPERVISOR` | 主管 Agent 调度子 Agent 协作 |
| 循环 | `LOOP` | 按消息源与匹配条件迭代执行，可配置最大次数 |
| A2A | `A2A` | 调用远程智能体（Agent-to-Agent） |
| Harness | `HARNESS` | 基于 AgentScope 的 Harness Agent，支持 Docker 沙箱（`io.zz.agent.sandbox.enabled`） |

- **流式对话**：`POST /agent/chat/stream/debug`（SSE）输出 `delta` / `tool_call` / `tool_result` / `rag_reference` / `done` 事件；Harness 与裸模型分别提供 `/harness/chat/stream/debug`、`/model/chat/stream/debug`。
- **记忆与会话**：按 `threadId` 隔离，Checkpoint 支持 `MYSQL` / `REDIS` / 内存三种 Savers；`agent_user_session` / `agent_user_msg` 落库会话历史，RAG 引用随消息保存。
- **RAG Hook**：`BEFORE_AGENT` 阶段自动召回并注入 SystemMessage，收集请求级引用来源。

### 2. 工具、Skill 与 MCP

| 模块 | 能力 |
| --- | --- |
| Tool | 扫描 `@Tool` Bean 自动注册 `ToolCallbackProvider`；HTTP 工具回调 `HttpToolCallback`；内置 RAG 检索与系统工具；`/tool/call` 可直接调用 |
| Skill | 技能定义、关联与技能包上传注册（`skill` / `skill_tool` / `agent_skill`） |
| MCP | MCP Server / Tool 管理，`/mcp-server/tool/refresh` 拉取并刷新工具列表 |
| Agent 关联 | `agent_tool` / `agent_skill` / `agent_knowledge` 为 Agent 绑定可调用的工具、技能与知识库 |

### 3. RAG 知识库

三级从属模型：**知识库（`knowledge`）→ 集合（`knowledge_collection`）→ 文档（`knowledge_document`）**，向量实例（`knowledge_data_source`）挂在知识库层，当前支持 Qdrant（gRPC）。

- 文档解析：TIKA / DOCLING 抽取，可配置分片策略；处理状态 `PENDING → PROCESSING → PROCESSED / FAILED`，支持失败文档重处理。
- 检索：相似度检索 + 元数据过滤，提供 `/rag/knowledge/recall-test` 召回测试。
- 一个知识库下多集合共享同一向量实例，集合名遵循 Qdrant 命名规则。

### 4. 模型管理与多租户

- 多厂商 / 多模型 / 凭据管理（`model_vendor` / `model` / `model_credential`），支持拉取远端模型列表；兼容 OpenAI 协议，可通过 `AI_OPENAI_API_KEY` / `AI_OPENAI_BASE_URL` / `AI_OPENAI_MODEL` 覆盖默认配置。
- Agent、RAG、工具等数据均带 `tenant_id`，与业务数据一样按租户隔离。

## 技术架构

| 层 | 技术 | 说明 |
| --- | --- | --- |
| **AI 能力（核心）** | Spring AI（OpenAI 兼容）/ Qdrant / AgentScope | Agent 编排、Tool / MCP / Skill、RAG 向量检索、Harness 沙箱 |
| 后端框架 | Java 25 / Spring Boot 4.1 / Maven 多模块 | 统一 `revision` 版本管理，BOM 集中在 `zz-dependencies` |
| 持久层 | MyBatis-Plus 3.5.17 / MySQL 8.4 | 分页、条件构造、逻辑删除等通用封装 |
| 对象映射 | MapStruct 1.6.3 / Lombok 1.18.46 | 编译期 DTO 转换，消除样板代码 |
| 服务网关 | Spring Cloud Gateway（WebFlux） | JWT 鉴权、Trace、Sentinel 限流/熔断、`lb://` 负载均衡 |
| 注册配置 | Nacos 3.2 | 服务发现与配置中心（本地可走静态服务列表） |
| 消息总线 | RocketMQ 5.5 | 事件驱动（生产/消费解耦） |
| 缓存 | Redis 8 | 缓存、分布式能力与 Agent Checkpoint |
| 业务模块 | Flowable 8 / 润乾 SPL / 内置 MOCK 通道 | 工单审批流、报表计算引擎、电商支付与物流（本地可 MOCK） |
| 前端框架 | Vue 3.5 / Vite 8 / TypeScript | 组合式 API，类型安全 |
| 前端 UI | Ant Design Vue 4 / Tailwind CSS 4 | 基于 Vben Admin 5 全家桶 |
| 前端工程 | pnpm 11 / Turbo 2 | monorepo workspace，任务编排与增量构建 |
| 移动应用 | Expo SDK 58 / React Native 0.88 / Expo Router | 一套代码适配 Android / iOS 手机与平板，EAS Update 热更新 |

## 其他核心能力

- **用户与权限（RBAC）**：用户、角色、菜单、应用、组织架构、登录日志，支持手机号/邮箱 SSO 登录；角色可分配菜单与数据权限；岗位由主数据统一维护。
- **基础设施服务**：OSS 对象存储、邮件、短信、验证码、数据字典、配置中心、公告、消息中心（MCS）、操作日志、短链、区域（省市区镇）等通用后台能力。
- **通用开发能力**：
  - 敏感字段加密：实体字段标注 `@EncryptField` 即由 MyBatis 拦截器统一 AES 加解密；
  - 事件驱动：基于 RocketMQ 的事件生产/消费，变更自动发事件；
  - 声明式服务间调用：`@HttpExchange` 契约（`api` 模块）供其他服务引用；
  - 代码模板与分层规范：统一 `controller → service → mapper → entity` 分层与 `docs/vibe/skills/be` 脚手架，保证多模块风格一致。
- **工程化支撑**：网关统一鉴权与限流熔断、OpenAPI 文档（SpringDoc）、前端内置 dev 代理与 ESLint/OxLint/StyleLint/cspell/lefthook/commitlint 规范链。

## 业务模块（电商 / 工单 / 报表）

除 AI 平台与后台底座外，仓库已内置多条完整业务线，均为独立后端服务 + 前端页面：

| 业务域 | 服务 / 端口 | 数据库 | 核心能力 |
| --- | --- | --- | --- |
| 电商（ECS） | `zz-server-ecs` / `8095` | `zz_ecs` | 商品中心（分类 / 品牌 / SPU / SKU / 属性）、购物车（下单唯一来源）、订单与售后、支付渠道 / 支付单 / 退款、TMS 物流；门店统一由主数据 `md_store` 维护；收货地址与权益发放通过 `zz-member-api` 远程调用会员服务，不再维护会员 / WMS 实现。本地开发默认开启支付与物流 MOCK。 |
| 工单（Ticket） | `zz-server-ticket` / `8097` | `zz_ticket` | 报障 / 需求 / 投诉 / 咨询建单，工单分类与类型、SLA 配置与超时预警、工作组自动分派、认领 / 转派、沟通记录、解决 / 关闭与统计；审批环节复用 `zz-server-flow`（`8094`，Flowable 8）的流程定义、待办与审批动作。 |
| 报表（Report） | `zz-server-report` / `8096` | `zz_report` | 数据源维护（MySQL / PostgreSQL）、数据集 DSL → 润乾 SPL 翻译与复用、报表分类树、列表报表与大屏报表定义、可视化设计器（拖拽画布 + ECharts 指标卡 / 柱线饼 / 仪表盘等）、执行预览、Excel 异步导出与免登录分享。 |
| 会员中心（Member） | `zz-server-member` / `8100` | `zz_member` | 从 ECS 会员子域拆分的独立服务：会员主档（core）、积分/余额账户与流水（account）、权益规则与发放（benefit）、优惠券与会员分类；通过 `zz-member-api` 向 ECS 提供地址 / 权益查询与权益发放能力；前端菜单 `/member`。 |
| 仓储（WMS） | `zz-server-wms` / `8099` | `zz_wms` | 从 ECS 库存子域重新建模的独立服务：仓库 / 库区 / 库位主数据、LPN 库存真源、冻结单、出入库 / 调拨单据与作业任务；以 LPN + 流水替代 ECS 旧 `wms_inventory` 台账。 |
| 社交（SNS） | `zz-server-sns` / `8101` | `zz_sns` | 小程序 / 小红书业务域：账号凭证、粉丝同步、私信与会话、分析快照、文章草稿与发布。 |

> 以上服务经网关 `/ecs`、`/ticket`、`/report`、`/flow`、`/member`、`/wms`、`/sns` 路由；开发模式下 Vite 直连对应端口（8094–8101）。

## AI 编程上下文资产（vibe）

仓库本身就是 AI 友好的：`docs/vibe` 维护一套 **Agent → Rules → Skills** 三层上下文资产，配套根目录 `agent.md` 与各子项目 `AGENT.md`，让 AI 编程工具在会话开始时即可加载项目铁律、按场景读取规范，并使用代码模板/脚手架完成任务——规则正文只维护在子项目真源，避免双份漂移。

## 仓库结构

```
zz/
├── io-zz-be/              # 后端：Spring Boot 多模块
│   ├── zz-server-agent/   # AI 智能体：Agent / Tool / MCP / Skill / RAG / Model
│   ├── zz-server-ecs/     # 电商：商品 / 购物车 / 订单 / 支付 / TMS
│   ├── zz-server-member/  # 会员中心：会员 / 账户 / 权益 / 优惠券
│   ├── zz-server-wms/     # 仓储：LPN 库存 / 出入库 / 调拨 / 作业任务
│   ├── zz-server-flow/    # 工作流：Flowable 流程定义与审批
│   ├── zz-server-ticket/  # 工单：建单 / SLA / 分派 / 统计
│   ├── zz-server-sns/     # 社交：账号 / 粉丝 / 私信 / 分析 / 文章
│   └── zz-server-report/  # 报表：数据集 / 设计器 / 大屏（润乾 SPL）
├── io-zz-fe/              # 前端：Vben Admin 5 monorepo（核心应用 apps/web-antd）
├── io-zz-app/              # 移动应用：Expo + React Native（Android / iOS 手机与平板）
├── docs/vibe/             # AI 编程上下文资产（Agent / Rules / Skills）
└── agent.md               # 项目导航（AI 编程工具入口）
```

| 子项目 | 技术栈 | 说明 |
| --- | --- | --- |
| [`io-zz-be`](./io-zz-be) | Java 25 / Spring Boot 4.1 / MyBatis-Plus / Spring Cloud Gateway / Nacos / RocketMQ / Spring AI / Qdrant | 多模块后端，智能体服务详见其 [README](./io-zz-be/README.md) |
| [`io-zz-fe`](./io-zz-fe) | Vue 3 / Vite 8 / Ant Design Vue 4 / pnpm / Turbo | 管理后台前端，详见其 [README](./io-zz-fe/README.md) |
| [`io-zz-app`](./io-zz-app) | Expo SDK 58 / React Native 0.88 / TypeScript / Expo Router | 内部移动应用，详见其 [README](./io-zz-app/README.md) |

## 快速体验

1. 启动后端依赖（MySQL / Redis / Qdrant，可选 Nacos / RocketMQ），初始化数据库并启动服务：智能体 `8093`、工作流 `8094`、电商 `8095`、报表 `8096`、工单 `8097`、网关 `8080`。各模块数据库（`zz_iam` / `zz_infra` / `zz_agent` / `zz_flow` / `zz_ecs` / `zz_report` / `zz_ticket`）的建表脚本位于对应服务 `server/src/test/resources/mysql/`，详见 [后端 README](./io-zz-be/README.md)。
2. 安装前端依赖并启动开发服务器（端口 5666）：

```shell
cd io-zz-fe
pnpm install
pnpm dev
```

浏览器访问 `http://localhost:5666`，接口经 Vite 代理转发至本地后端；智能体接口文档可在 `http://localhost:8093/v3/api-docs` 查看。

3. 启动移动应用（独立 npm 工程，适配 Android / iOS 手机与平板）：

```shell
cd io-zz-app
npm install
cp .env.example .env
npm start
```

热更新发布与原生构建命令见 [`io-zz-app/README.md`](./io-zz-app/README.md)。

## 界面预览

> 管理后台主界面（前端 `io-zz-fe` 渲染，对接后端多套服务）。

**智能体（agent）—— Agent / MCP / Skill / Tool / RAG 管理**

![智能体](./docs/images/agent.png)

**电商（ecs）—— 商品 / 订单 / 支付 / 仓储物流**

![电商](./docs/images/ecs.png)

**工单（ticket）—— 建单 / SLA / 分派 / 统计**

![工单](./docs/images/ticket.png)

**报表（report）—— 数据集 / 报表设计器 / 大屏**

![报表设计器](./docs/images/report.png)

![报表大屏](./docs/images/report-screen.png)

**管理后台**

![管理后台](./docs/images/op.png)

**IAM（iam）**

![IAM](./docs/images/iam.png)

**基础设施（infra）**

![基础设施](./docs/images/infra.png)

## 环境要求

- 后端：JDK 25、Maven 3.9+、MySQL 8.4、Redis 8；Agent RAG 需 Qdrant（可选 Nacos 3.2 / RocketMQ 5.5）。
- 前端：Node.js `^22.18.0 || ^24.12.0`、pnpm `>= 11.0.0`。
- 移动应用：Node.js 与前端一致、npm（独立工程）；原生调试与出包另需 Android Studio / Xcode。

## 安全提示

仓库内出现的 `zz@2026`、Nacos token、Agent API Key 等均为**本地演示默认值**。开源或部署前请：
- 全部替换为强口令；
- 通过环境变量 / 配置中心注入敏感信息（加密密钥、API Key 等）；
- 不要复用任何本地调试密钥。

## 商务联系

商务合作、技术咨询与定制开发，欢迎通过微信联系（扫码添加，请备注「io-zz」）。

**微信：Zzz**

<img src="./docs/images/my_wx.jpg" alt="商务联系微信二维码" width="220" />

## License

前端子工程以 **MIT** 声明（基于 [vue-vben-admin](https://github.com/vbenjs/vue-vben-admin) 二次开发）。后端 License 见 [`io-zz-be`](./io-zz-be)。
