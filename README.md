# io-zz

> 企业级开源开发框架（前后端分离 monorepo），开箱即用的后台管理系统脚手架，内置用户权限、基础设施服务与 AI 智能体平台。

**io-zz** 是一套面向企业应用的开源开发框架，后端基于 **Java 25 + Spring Boot 4.1** 的多模块架构，前端基于 **Vue 3 + Vben Admin 5**。它提供了一套统一的工程规范、通用能力库与代码模板，帮助团队快速搭建可落地的业务系统，而不是从零造轮子。

## 技术架构

| 层 | 技术 | 说明 |
| --- | --- | --- |
| 后端框架 | Java 25 / Spring Boot 4.1 / Maven 多模块 | 统一 `revision` 版本管理，BOM 集中在 `zz-dependencies` |
| 持久层 | MyBatis-Plus 3.5.17 / MySQL 8.4 | 分页、条件构造、逻辑删除等通用封装 |
| 对象映射 | MapStruct 1.6.3 / Lombok 1.18.46 | 编译期 DTO 转换，消除样板代码 |
| 服务网关 | Spring Cloud Gateway（WebFlux） | JWT 鉴权、Trace、Sentinel 限流/熔断、`lb://` 负载均衡 |
| 注册配置 | Nacos 3.2 | 服务发现与配置中心（本地可走静态服务列表） |
| 消息总线 | RocketMQ 5.5 | 事件驱动（生产/消费解耦） |
| 缓存 | Redis 8 | 缓存与分布式能力 |
| AI 能力 | Spring AI（OpenAI 兼容）/ Qdrant | 智能体编排与 RAG 向量检索 |
| 前端框架 | Vue 3.5 / Vite 8 / TypeScript | 组合式 API，类型安全 |
| 前端 UI | Ant Design Vue 4 / Tailwind CSS 4 | 基于 Vben Admin 5 全家桶 |
| 前端工程 | pnpm 11 / Turbo 2 | monorepo workspace，任务编排与增量构建 |

## 核心能力

- **用户与权限（RBAC）**：用户、角色、菜单、岗位、应用、组织架构、登录日志，支持手机号/邮箱 SSO 登录；角色可分配菜单与数据权限。
- **基础设施服务**：OSS 对象存储、邮件、短信、验证码、数据字典、配置中心、公告、消息中心（MCS）、操作日志、短链、区域（省市区镇）等通用后台能力。
- **AI 智能体平台**：Agent 形态编排（ReAct / Flow / Sequential / Parallel / LlmRouting / Supervisor / Loop / A2A）、技能（Skill）/ 工具（Tool）/ MCP 集成、基于 Qdrant 的 RAG 知识库（知识库 → 集合 → 文档三级从属）。
- **通用开发能力**：
  - 敏感字段加密：实体字段标注 `@EncryptField` 即由 MyBatis 拦截器统一 AES 加解密；
  - 事件驱动：基于 RocketMQ 的事件生产/消费，变更自动发事件；
  - 声明式服务间调用：`@HttpExchange` 契约（`api` 模块）供其他服务引用；
  - 代码模板与分层规范：统一 `controller → service → mapper → entity` 分层与 `docs/vibe/skills/be` 脚手架，保证多模块风格一致。
- **工程化支撑**：网关统一鉴权与限流熔断、OpenAPI 文档（SpringDoc）、前端内置 dev 代理与 ESLint/OxLint/StyleLint/cspell/lefthook/commitlint 规范链。

## 仓库结构

```
zz/
├── io-zz-be/        # 后端：Spring Boot 多模块（网关 / 用户中心 / 基础设施 / 智能体 / 工单系统）
├── io-zz-fe/        # 前端：Vben Admin 5 monorepo（核心应用 apps/web-antd）
└── agent.md         # 项目导航（AI 编程工具入口）
```

| 子项目 | 技术栈 | 说明 |
| --- | --- | --- |
| [`io-zz-be`](./io-zz-be) | Java 25 / Spring Boot 4.1 / MyBatis-Plus / Spring Cloud Gateway / Nacos / RocketMQ / Qdrant | 多模块后端，详见其 [README](./io-zz-be/README.md) |
| [`io-zz-fe`](./io-zz-fe) | Vue 3 / Vite 8 / Ant Design Vue 4 / pnpm / Turbo | 管理后台前端，详见其 [README](./io-zz-fe/README.md) |

## 快速体验

1. 启动后端依赖（MySQL / Redis / Nacos / RocketMQ / Qdrant），初始化数据库，运行后端服务（端口 8091/8092/8093 + 网关 8080）。详见 [后端 README](./io-zz-be/README.md)。
2. 安装前端依赖并启动开发服务器（端口 5666）：

```shell
cd io-zz-fe
pnpm install
pnpm dev
```

浏览器访问 `http://localhost:5666`，接口经 Vite 代理转发至本地后端。

## 界面预览

> 管理后台主界面（前端 `io-zz-fe` 渲染，对接后端多套服务）。

**管理后台**

![管理后台](./docs/images/op.png)

**用户中心（uc）**

![用户中心](./docs/images/uc.png)

**基础设施（infra）**

![基础设施](./docs/images/infra.png)

**智能体（agent）**

![智能体](./docs/images/agent.png)

## 环境要求

- 后端：JDK 25、Maven 3.9+、MySQL 8.4、Redis 8。
- 前端：Node.js `^22.18.0 || ^24.12.0`、pnpm `>= 11.0.0`。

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
