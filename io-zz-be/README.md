# io-zz-be

多模块 Maven 后端工程（groupId：`io.zz`）。基于 **Java 25 + Spring Boot 4.1** 构建，提供IAM、基础设施（邮件/短信/OSS/验证码/字典/配置等）、以及面向 AI 智能体（Agent / MCP / Skill / Tool / RAG）的业务能力，统一由 Spring Cloud Gateway 做鉴权、限流与路由。

> 详细开发规范与分层约定见仓库内 [`AGENT.md`](./AGENT.md)（AI 编程工具会在会话开始时自动加载）。

## 特性

- **统一技术底座**：Java 25、Spring Boot 4.1、MyBatis-Plus 3.5.17、MapStruct 1.6.3、Lombok 1.18.46。
- **网关层**（`zz-gateway`）：基于 Spring Cloud Gateway（WebFlux）做 JWT 解析、Trace、限流/熔断（Sentinel）、`lb://` 负载均衡与服务发现（Nacos）。
- **IAM**（`zz-server-iam`）：用户、角色、菜单、应用、组织架构、登录日志、SSO（手机号/邮箱登录）；岗位由主数据维护。
- **基础设施**（`zz-server-infra`）：OSS、邮件、短信、验证码、数据字典、配置中心、公告、消息中心（MCS）、操作日志、短链、DTS、区域（省市区镇）等。
- **智能体**（`zz-server-agent`）：Agent 形态编排（ReAct / Flow / Sequential / Parallel / LlmRouting / Supervisor / Loop / A2A）、技能/工具关联、模型配置、RAG 知识库（基于 Qdrant 向量库），基于 Spring AI（OpenAI 兼容协议）。
- **敏感字段加密**：实体字段标注 `@EncryptField` 即由 MyBatis 拦截器统一 AES 加解密。
- **多租户**：以 `tenant_id` 做数据隔离；`store_id` 是履约门店，不参与租户隔离。

## 技术栈

| 分类 | 组件 |
| --- | --- |
| 语言 / 框架 | Java 25、Spring Boot 4.1.0、Spring Cloud |
| 持久层 | MyBatis-Plus 3.5.17、MySQL 8.4 |
| 缓存 / 中间件 | Redis 8、RocketMQ 5.5、Nacos 3.2 |
| 网关 | Spring Cloud Gateway（WebFlux）、Spring Cloud Sentinel、LoadBalancer |
| AI | Spring AI（OpenAI 兼容协议，默认阿里云百炼 DashScope `qwen-plus`）、Qdrant（向量库） |
| 构建 | Maven（多模块，`flatten-maven-plugin` 统一 `revision` 版本） |

## 架构与模块

```
io-zz-be
├── zz-dependencies/      # 依赖 BOM，集中管理所有版本
├── zz-gateway/           # 网关：鉴权 / 限流 / 路由（默认端口 8080）
├── zz-support-libs/      # 公共库：common / dao / event / web / redis / cloud
├── zz-server-infra/      # 基础设施服务（端口 8091）
│   ├── api/              # 对外契约：@HttpExchange 声明式 HTTP 接口
│   └── server/           # 业务实现：controller / service / entity / dao / event
├── zz-server-iam/         # IAM 服务（端口 8092）
├── zz-server-agent/      # 智能体服务（端口 8093）
└── zz-server-report/     # 报表服务（端口 8096，润乾 SPL 计算引擎）
```

| 模块 | artifactId | 默认端口 | 职责 |
| --- | --- | --- | --- |
| `zz-gateway` | `zz-gateway` | 8080 | JWT 鉴权、Trace、Sentinel 限流/熔断、静态/`lb://` 路由 |
| `zz-server-infra` | `zz-infra-server` | 8091 | OSS / 邮件 / 短信 / 验证码 / 字典 / 配置 / 公告 / MCS / 操作日志 / 短链 / 区域 |
| `zz-server-iam` | `zz-iam-server` | 8092 | 用户 / 角色 / 菜单 / 应用 / 组织 / 登录日志 / SSO |
| `zz-server-agent` | `zz-agent-server` | 8093 | Agent / MCP / Skill / Tool / RAG（Qdrant） |
| `zz-server-report` | `zz-report-server` | 8096 | 报表数据集（DSL→SPL，可复用）/ 报表定义（列表、大屏展示配置）/ JDBC 数据源维护 |
| `zz-server-sns` | `zz-sns-server` | 8101 | 社交服务（小程序 / 小红书粉丝与消息），当前仅服务骨架 |

## 环境要求

- **JDK 25**（项目 `java.version=25`，请使用 JDK 25 编译运行）。
- **Maven 3.9+**。
- **MySQL 8.4**（数据库：`zz_infra` / `zz_iam` / `zz_agent` / `zz_flow` / `zz_ecs` / `zz_report`）。
- **Redis 8**（用于缓存与分布式能力）。
- 可选中间件：**Nacos 3.2**（服务发现/配置）、**RocketMQ 5.5**（事件总线）、**Qdrant**（Agent RAG 向量库）。

> 本地开发默认走 `mode: local`（静态服务列表），**无需启动 Nacos**；生产环境可切换为 `mode: NACOS`。

### 中间件快速启动（Podman / Docker）

仓库已提供 [`PODMAN_ENV.md`](./PODMAN_ENV.md) 的快速启动命令，节选如下（用户名/密码均为本地默认值，生产请务必修改）：

```shell
# Redis
podman run -d --name redis_server -p 6379:6379 redis:8.8.0 --requirepass zz@2026

# MySQL
podman run -d --name mysql-8.4.10 -p 3306:3306 -e MYSQL_ROOT_PASSWORD="zz@2026" mysql:8.4.10

# Nacos（可选，本地开发可跳过）
podman run -d --name nacos-standalone-derby -e MODE=standalone \
  -e NACOS_AUTH_TOKEN=UUtvVHloUnh3U3N2T05icXhtYkxWQXRlamFERmdwaHA= \
  -e NACOS_AUTH_IDENTITY_KEY=root -e NACOS_AUTH_IDENTITY_VALUE=zz@2026 \
  -p 8848:8848 nacos/nacos-server:v3.2.3

# RocketMQ（可选，事件总线）
podman run -d --name rmqnamesrv -p 9876:9876 apache/rocketmq:5.5.0 sh mqnamesrv

# Qdrant（可选，Agent RAG）
podman run -d --name qdrant -p 6333:6333 -e QDRANT__SERVICE__API_KEY=zz@2026 qdrant/qdrant:latest
```

## 数据库初始化

各模块建表脚本位于：

```
zz-server-infra/server/src/test/resources/mysql/*.sql
zz-server-iam/server/src/test/resources/mysql/*.sql
zz-server-agent/server/src/test/resources/mysql/*.sql
zz-server-report/server/src/test/resources/mysql/*.sql
```

请按模块对应的数据库（`zz_infra` / `zz_iam` / `zz_agent` / `zz_report`）执行相应 SQL 完成建表与初始数据导入。

### IAM 初始化数据（`zz-server-iam/.../mysql/data/iam-data.sql`）

该脚本向 `zz_iam` 库写入系统运行必需的种子数据，**所有记录 `tenant_id = 1`（系统租户 SYS）**，id 为固定值请勿手动修改。覆盖的表与关键记录如下：

| 表 | 说明 | 初始记录 |
| --- | --- | --- |
| `iam_tenant` | 系统租户 | `SYS`（id=1） |
| `iam_app` | 应用 | `ops-console`（内部运营平台，id=1）。`allow_login_types` 为 JSON 数组：`USERNAME_PASSWORD` / `PHONE_SMS` / `EMAIL` / `REFRESH_TOKEN` |
| `iam_app_item` | 应用发布项 | WEB 端 1.0.0（id=1） |
| ~~`iam_org`~~ | 组织架构已迁至主数据 | `zz_mdm.md_org` 统一维护（ID 1~4：`HEAD` / `TEC` / `SALE` / `DEV`） |
| `iam_post` | 岗位 | `CEO` / `CFO` / `COO` |
| `iam_account` | 用户 | `admin`（超级管理员，密码已 BCrypt 加密；`post_ids` 为空置 `NULL`） |
| `iam_role` | 角色 | `BASIC`(基础角色，数据权限 SELF) / `ADMIN`(超级管理员，数据权限 ALL) |
| `iam_resource` | 菜单 / 资源 | 共 52 条：`Dashboard`、`系统管理`(IAM/基础设施)、`Agent`(MCP/Skill/Tool/RAG 等)、`报表中心`(展示占位)，`id_path` 为分号包裹的祖先链 |
| `iam_role_resource` | 角色-资源 | `BASIC` → Dashboard 工作台 3 项；`ADMIN` → 其余全部管理菜单 |
| `iam_account_role` | 用户-角色 | `admin` 同时绑定 `BASIC` 与 `ADMIN` |

> 修改初始化数据后请同步更新本表。新增记录保持 id 递增且不重复；`id_path` 需遵循 `;祖先;...;自身;` 的分号包裹格式，否则菜单树会渲染异常。

## 快速开始

### 1. 编译

```shell
# 仅编译（推荐，先验证能否通过）
mvn -o -q -pl zz-server-infra/server -am compile

# 全量打包（跳过测试）
mvn clean package -DskipTests
```

### 2. 运行业务模块

每个业务模块以 Spring Profile `local` 启动（加载 `application-local.yaml`，关闭 Nacos 走静态服务列表）：

```shell
# 方式一：直接启动 jar（以 iam 为例）
java -jar zz-server-iam/server/target/zz-iam-server-*.jar --spring.profiles.active=local

# 方式二：使用提供的脚本（自动构建缺失的 jar 并后台启动，JVM 最大堆 256m）
./run-modules.sh iam infra agent          # 启动
./run-modules.sh status                  # 查看状态
./run-modules.sh stop iam infra agent     # 停止
```

各服务默认端口：infra `8091`、iam `8092`、agent `8093`、flow `8094`、ecs `8095`、report `8096`。

### 3. 运行网关

```shell
# 默认端口 8080，路由 /infra -> 8091、/iam -> 8092、/agent -> 8093
java -jar zz-gateway/target/zz-gateway-*.jar --spring.profiles.active=local
```

### 4. 接口文档（OpenAPI）

各服务启动后可通过 SpringDoc 查看接口定义：

- infra：`http://localhost:8091/v3/api-docs`
- iam：`http://localhost:8092/v3/api-docs`
- agent：`http://localhost:8093/v3/api-docs`

## 配置说明

- **Profile**：本地使用 `application-local.yaml`；生产请通过配置中心 / 环境变量覆盖，不要复用本地密钥。
- **本地共享配置**：后端根目录 `application-local.yml` 维护各服务通用项（数据库账号、加密密钥、JWT 密钥、事件、静态服务列表）；构建时由父 POM 打入 `classpath:io/zz/config/`，各服务及网关的 `application-local.yaml` 通过 `spring.config.import` 引用，只保留数据库名、端口及业务专属配置。网关只取 JWT 密钥，不依赖其中的业务库配置。
- **敏感字段加密密钥**：`io.zz.support.dao.encrypt.key`（Base64 的 16/24/32 字节 AES 密钥）。本地默认值仅用于调试，**生产环境必须由配置中心或环境变量覆盖**，缺失该密钥且开启加密时服务会启动失败。
- **Agent 模型**：默认走阿里云百炼 DashScope，可通过环境变量覆盖：
  - `AI_OPENAI_API_KEY`
  - `AI_OPENAI_BASE_URL`（默认 `https://dashscope.aliyuncs.com/compatible-mode/v1`）
  - `AI_OPENAI_MODEL`（默认 `qwen-plus`）
- **安全提示**：仓库内的 `zz@2026`、Nacos token、Agent API Key、JWT 默认密钥等均为**本地演示默认值**，开源/部署前请全部替换为强口令与环境变量注入，避免泄露。

## 多租户

本系统以 `tenant_id`（ 租户）进行数据隔离，业务查询按 `tenant_id` 归属判断；排查跨店访问、越权类问题时以 `tenant_id` 为准。

## 目录约定

- 业务代码根包：`io.zz.<模块名>`，严格分层 `controller → service(接口+impl) → mapper → entity`。
- 新增业务模块请参考 [`AGENT.md`](./AGENT.md) 中的 `docs/vibe/skills/be` 代码模板与 `docs/vibe/rules/be` 规则。

## 相关链接

- 前端工程：[`../io-zz-fe`](../io-zz-fe)
- 根目录导航：[`../agent.md`](../agent.md)

## License

详见仓库根目录 LICENSE。前端子工程以 MIT 声明。
