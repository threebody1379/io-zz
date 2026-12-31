# ADR-0015 SNS 模块首版：账号配置、平台适配、内容与消息

## 状态

提议

## 日期

2026-11-27

## 背景

`zz-server-sns` 目前只有服务骨架：端口 `8101`、库 `zz_sns`、应用码 `010`、业务根包 `io.zz.sns`，`api` 模块无任何契约；前端 `web-antd` 的 `api/sns`、`router/routes/modules/sns.ts`、`sns-menus.ts` 也均为空。网关路由 `/sns/**` 与本地服务注册已就绪。

新需求是支持微信、小红书的账号与开发信息（`appId` / `appSecret` / `token` 等），并提供获取分析、对话、发布文章、消息等能力。仓库已有可复用底座，但存在三处需要先定的边界：

- 第三方 HTTP 调用现有范式是 JDK HttpClient（微信支付、顺丰），`@HttpExchange` 只用于内部服务间契约；
- 敏感字段用 `@EncryptField` 加密落库，平台差异配置可用 `type → config JSON` 的范式（参照 `PayChannel`）；
- “对话”能力目前由 `zz-server-agent` 的 SSE controller 提供，但 `zz-agent-api` 为空、没有任何服务依赖它，跨服务调用尚无契约。

本 ADR 只定首版边界与建模方向，不含实现手册。

## 架构图

### 系统上下文与模块分层

```mermaid
flowchart LR
  subgraph FE["前端 web-antd"]
    UI["api/sns · views/sns"]
  end

  subgraph GW["网关"]
    G["/sns/**"]
  end

  subgraph SNS["zz-sns-server :8101 · io.zz.sns"]
    direction TB
    C["Controller<br/>POST + @RequestBody"] --> S["Service<br/>统一 DTO · 能力矩阵"]
    S --> T["SnsTokenProvider<br/>expires_at · 内存缓存 · 刷新"]
    S --> P["SnsPlatformClient<br/>WechatClient / XiaohongshuClient"]
    S --> M["Mapper"]
    T --> P
  end

  subgraph ST["存储"]
    DB[("MySQL zz_sns<br/>8 张表")]
    RDS[("Redis<br/>DistributedLock")]
  end

  subgraph EXT["外部平台"]
    WX["微信<br/>小程序 / 服务号 / 公众号"]
    XHS["小红书<br/>个人号 / 企业号"]
  end

  UI --> G --> C
  M --> DB
  T --> RDS
  P -->|JDK HttpClient| WX
  P -->|JDK HttpClient| XHS
  AGENT["zz-server-agent<br/>分析 / 对话"] -.->|本期不接入| S
```

### 核心数据关系

```mermaid
erDiagram
  SNS_EXTERNAL_ACCOUNT ||--|| SNS_EXTERNAL_ACCOUNT_TOKEN : "1:1 凭证"
  SNS_EXTERNAL_ACCOUNT ||--o{ SNS_EXTERNAL_FAN : "粉丝"
  SNS_EXTERNAL_ACCOUNT ||--o{ SNS_EXTERNAL_ARTICLE : "文章"
  SNS_EXTERNAL_ACCOUNT ||--o{ SNS_EXTERNAL_CONVERSATION : "会话"
  SNS_EXTERNAL_CONVERSATION ||--o{ SNS_EXTERNAL_MESSAGE : "消息"
  SNS_EXTERNAL_ACCOUNT ||--o{ SNS_EXTERNAL_ANALYSIS_SNAPSHOT : "分析快照"
  SNS_EXTERNAL_ACCOUNT ||--o{ SNS_EXTERNAL_API_LOG : "调用日志"
```

## 决策

### 1. 服务边界

在现有 `zz-server-sns/server` 内扩展，不新建服务、不拆分平台服务。`zz-server-sns/api` 首版保持为空，只有确需被其它服务调用时再声明 `@HttpExchange` 契约。不改动 `zz-server-agent`。领域对象统一放 `io.zz.sns.external.entity` 包（外部社交网络），不再按业务子域拆包；枚举内聚在各自实体中（如 `Platform` / `AccountType` 在 `Account`，`MessageDirection` / `MessageType` 在 `Message`）。

### 2. 租户与账号凭证

- 账号归属门店：`tenant_id = store_id`（ADR-0014）。账号用两级标识 `platform`（`WECHAT` / `XIAOHONGSHU`）+ `accountType`（`MINI_PROGRAM` / `SERVICE_ACCOUNT` / `OFFICIAL_ACCOUNT` / `XHS_PERSONAL` / `XHS_ENTERPRISE`）；唯一键为 `(tenant_id, platform, account_id, platform_account_id)`。服务号 / 订阅号若仅展示差异，可合并为 `OFFICIAL_ACCOUNT`，差异放 `config`。
- 账号主档放不经常变化的内容：`appId` / `appSecret` / 昵称 / 状态 / `config`；`appSecret` 用 `@EncryptField` 加密。`config` 沿用 `CouponTemplate` 的模式：实体存 `Map<String,Object>` JSON，结构由 `AccountType#getConfigClass()` 决定，配置类实现 `IAccountConfig`（微信 / 小红书各一份），新增账号类型只加配置类与枚举项，不改表结构。
- 高频变化的 `accessToken` / `refreshToken` / cookie 放 1:1 的 `sns_external_account_token`（子表无 `tenant_id`），同样加密落库，独立 `version` 做 CAS；刷新只写令牌表，不重写主表的 `appSecret`。
- 不设 `expiredToken` 字段：过期状态由绝对时间 `expires_at` 表达，已失效的旧 token 不保留明文，需要追溯时只在 `sns_external_api_log` 记脱敏指纹。
- Token 的过期判断与刷新统一收敛到 `SnsTokenProvider`，按账号加分布式锁防止并发刷新打爆平台接口。日志、事件快照中凭证一律脱敏，禁止写入 `ext`。

### 3. 首版对象与表

建表脚本放 `zz-server-sns/server/src/test/resources/mysql/sns.sql`，按 `docs/vibe/rules/be/zz-persistence.mdc` 继承对应基类并带基础字段；后续结构变更按 `io-zz-be/AGENT.md` §2 #12 打印 `ALTER TABLE` 迁移 DDL。

| 表 | 职责 |
| --- | --- |
| `sns_external_account` | 账号主档：平台、账号类型、`appId`、加密 `appSecret`、昵称、状态、`config` JSON（按 `accountType` 映射配置类） |
| `sns_external_account_token` | 运行时令牌（1:1，子表无 `tenant_id`）：加密的 `access_token` / `refresh_token` / cookie、`expires_at` / `refresh_expires_at`、`status`、`last_refresh_time` / `last_refresh_error`、`version` |
| `sns_external_fan` | 粉丝档案：平台 + 平台粉丝 ID 唯一，只存拉取时的快照字段 |
| `sns_external_article` | 文章内容：标题 / 正文 / 封面、草稿与发布状态、平台文章 ID、发布时间、发布结果 |
| `sns_external_conversation` | 平台私信会话：平台会话 ID、参与账号、最近消息快照 |
| `sns_external_message` | 消息明细：方向（收 / 发）、消息类型、内容、时间；append-only，未读由会话推导 |
| `sns_external_analysis_snapshot` | 分析指标快照：平台原始指标 + 采集时间；append-only |
| `sns_external_api_log` | 第三方调用日志：平台、接口、请求摘要、状态、耗时、错误；append-only，敏感字段脱敏 |

不维护粉丝数 / 阅读量的实时汇总台账：分析按需查询 `sns_external_analysis_snapshot` 的最新快照。子表若不带 `tenant_id`，查询入口必须先经父表校验归属，防止跨租户越权。

#### 3.1 多平台建模

- 业务表统一带 `platform` 与 `account_type`；唯一键按 `(tenant_id, platform, account_id, 平台业务 ID)` 设计，不用平台 ID 单独作全局唯一。
- 账号 `config` 沿用 `CouponTemplate`：实体字段是 `@TableField(typeHandler = Jackson3TypeHandler.class)` 的 `Map<String,Object>`，结构由 `AccountType#getConfigClass()` 指向的 `IAccountConfig` 实现类决定；`/web-options` 下发 `configClass` 与 `ConfigFieldUtils.getConfigFields(...)` 供前端动态渲染，敏感值不得放 `config`。
- 公共表只存跨平台稳定的身份 / 状态 / 时间字段；平台差异放 `ext` JSON，按 `(platform, accountType)` 反序列化强类型 `XxxExt`：
  - `sns_external_fan`：`union_id` 为公共列；小红书笔记数 / 粉丝数、微信分组 / 标签 / 订阅场景放 `ext`。
  - `sns_external_article`：`content_type`（`HTML` / `MARKDOWN` / `TEXT` / `XHS_STRUCTURED`）+ 正文为公共列；小红书图片 / 话题、微信 `digest` / `thumb_media_id` / `media_id` 放 `ext`。
  - `sns_external_message`：`msg_type` 为公共列；各平台原始 payload 放 `ext`。
  - `sns_external_analysis_snapshot`：`metric_type` + `stat_date` + `collect_time` 为公共列，指标放 `metrics` JSON，不按平台加指标列。
- `ext` 只放不参与筛选 / 排序 / 统计的字段，不建 JSON 索引；某平台字段一旦需要筛选 / 关联，提升为公共列或建专用索引表（如粉丝标签要筛选 → `sns_external_fan_tag`）。
- 新增平台 = 新增适配器 + `XxxExt` 类 + 枚举值，公共表结构不动。

### 4. 平台适配层

- 定义 `SnsPlatformClient` 接口，统一方法：`fetchFans` / `fetchAnalysis` / `pullMessages` / `replyMessage` / `publishArticle` / `refreshToken`，另加 `capabilities(accountType)` 返回支持的能力集合（`FANS` / `ANALYSIS` / `MESSAGE` / `PUBLISH_ARTICLE` / `REPLY`）。不支持的能力由 Service 直接返回 `INVALID_PARAMS`，不打平台接口。
- 按 `(platform, accountType)` 分发：`WechatClient` 作为基类承载 token / 签名等共性，小程序 / 服务号 / 公众号差异在子类实现；`XiaohongshuClient` 独立实现。放在 `io.zz.sns.platform` 包，HTTP 调用用 JDK HttpClient（参照微信支付 / 顺丰实现），不走 `@HttpExchange`。
- Service 层只认统一 DTO；鉴权、分页、字段映射等平台差异只留在适配器。新增平台 = 新增适配器 + `XxxExt` 类 + 配置类 + 账号类型枚举值。

### 5. 凭证与 Token 生命周期

- **写入**：`expires_at = 平台返回时间 + expires_in - 5 分钟`（UTC，`datetime(3)`）；用绝对时间而非剩余秒数，避免重启 / 时钟漂移导致误判。
- **读取**：`SnsTokenProvider.resolve(accountId)` 先看单实例内存缓存（仅减少解密，DB 是真源）；未过期直接返回。
- **刷新**：过期或临近过期时用 `DistributedLock.execute("sns:token:refresh", accountId, ...)` 按账号加锁，锁内二次校验后调平台刷新；成功则写回 `sns_external_account_token`（`version` CAS）、清缓存、发 `SnsTokenRefreshed` 事件（payload 不含 token）。
- **平台提前失效**：捕获平台错误码（微信 `40001/42001`、小红书 `401`）→ 强制失效缓存 → 刷新 → 原请求只重试一次，仍失败才抛业务异常。
- **失败处理**：刷新失败置 `status=REFRESH_FAILED`，旧 token 保留到 `expires_at`，错误脱敏写 `sns_external_api_log`；`refresh_token` 失效置 `REVOKED`，要求重新授权。
- **触发方式**：首版懒刷新 + 手动「刷新凭证」接口；骨架无 `@EnableScheduling`，不引入定时扫描与 MQ。后续可扫 `expires_at < now + 10min` 的账号做主动刷新。
- **平台差异**：微信公众号 / 小程序是应用级 token（`appId + appSecret` 换取，约 2 小时，无 `refresh_token`，刷新后旧 token 有短暂共存期）；小红书通常是 OAuth2 `access_token + refresh_token`；开放平台代运营是 `authorizer_access_token + authorizer_refresh_token`。差异由 `SnsPlatformClient` 实现承担，Service 只拿统一 `TokenSnapshot`。

### 6. 能力口径

- **获取分析 / 粉丝 / 消息**：提供手动同步接口，拉取后落库；业务列表只读本地表。骨架当前无 `@EnableScheduling`，首版不引入定时任务与 MQ。
- **发布文章**：本地先存草稿，调用平台成功后回写平台文章 ID 与状态，失败保留错误信息并支持重试。首版不做审核流与定时发布。
- **消息 / 对话**：首版只做平台私信的会话与收发（人工对话）。微信没有主动拉取粉丝消息的开放接口：收信由公众号 XML 事件回调落 `sns_external_message`，会话快照与未读水位由回调 / 回复流程维护，回复走 `/cgi-bin/message/custom/send`（首版仅文本）；`pullMessages` 在适配层保留默认拒绝并留调用日志，供后续支持主动拉取的平台实现。**AI 辅助对话不进首版**：agent 侧只有 SSE controller、`zz-agent-api` 无契约，是否接、怎么接另开决策。

### 7. API 与前端

后端遵循 `io-zz-be/AGENT.md` 铁律：POST + `@RequestBody`、请求 / 返回模型定义在 Service 接口内部类、写操作带 `WebOperator`、实际变更发 `Upserted` 事件、校验用 `Zssert`。前端不新建 app：在 `web-antd` 的 `src/api/sns/` 与 `src/views/sns/` 按域扩展，路由在 `router/routes/modules/sns.ts`、菜单在 `router/sns-menus.ts` 登记。

### 8. 首版不做

多平台一键分发、评论与舆情、自动回复规则引擎、素材库、视频发布、MCP 工具暴露、平台授权回调页（首版凭证人工录入）。

## 后果

正向：

- 复用已就绪的 SNS 服务 / 前端骨架与现有基础设施，首版改动集中在一个服务内；
- 凭证加密与平台差异配置分离，微信多形态与小红书共用公共表，新增平台不需要改表结构；
- 分析指标按 `metric_type` + JSON 存储，不会因平台指标不同而持续加列；
- 分析与消息落本地快照，查询侧不依赖第三方接口可用性，后续做报表 / 检索有稳定数据源。

代价与约束：

- 数据是拉取快照，存在延迟；平台侧修改不会实时反映到本地；
- 手动录入凭证对运营不友好；首版无定时主动刷新，长期不调用的账号要等到使用时才触发刷新；
- 平台官方接口权限（尤其小红书发布 / 数据接口）可能受限，功能可用性取决于账号资质与接口申请结果；
- AI 对话留到后续意味着本期的“对话”只覆盖平台私信。

## 备选方案

1. **按平台拆独立服务**：隔离性更好，但重复运维与多库，首版收益不足。已否决。
2. **文章 / 消息合到一张通用内容表用 `type` 区分**：字段取交集后大量 nullable，状态机也会混在一起。已否决。
3. **静态凭证与高频令牌混放一张表**：刷新会重写 `app_secret` 密文并与配置变更争用 `version`。已改为静态配置放 `sns_external_account`、高频令牌放 `sns_external_account_token`；凭证整体放配置中心仍否决（账号生命周期割裂、多账号难表达），配置中心只放全局应用级配置。
4. **首版直接接 agent 做 AI 对话**：需先补 `zz-agent-api` 契约并解决 SSE 跨服务调用，范围超出首版。暂缓。

## 待讨论问题

1. 微信具体形态是公众号、小程序还是视频号？小红书是个人号还是企业号？接口权限差异直接影响可行性。
2. 凭证首版人工录入，还是要支持平台授权回调自动获取？
3. 分析指标的来源与口径：平台官方数据接口、导出的报表，还是自行按消息 / 文章统计？
4. “对话”是否必须包含 AI 辅助？若是，走新建 `zz-sns-api` 契约调用 agent，还是前端直连 agent？
5. 同步实时性要求与历史保留时长；是否需要 MQ 异步化（当前骨架无调度与消费者）。
6. 发布是否需要审核 / 多人协作流程？
