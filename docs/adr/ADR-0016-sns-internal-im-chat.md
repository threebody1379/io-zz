# ADR-0016 SNS 内部 IM 简版：单服务内嵌 WebSocket，复用 IAM 账号

## 状态

提议

## 日期

2026-11-30

## 背景

需求是在 `sns` 下做一个**内部员工 IM**，参考 `/Users/zeo/Documents/Works/OpenSource/box-im` 的简版实现，账号体系沿用 IAM 的 `account`，不另建用户体系。

先明确现状约束：

- `zz-server-sns/server` 是 Servlet 服务（端口 `8101`、库 `zz_sns`、业务根包 `io.zz.sns`），当前只有 `io.zz.sns.external` 域的 8 张表；其中 `sns_external_message` 是**微信 / 小红书平台粉丝私信**，与内部员工 IM 是两个业务，不能复用或混写。
- 网关是 WebFlux 的 `ZzAuthFilter`：只从 `Authorization: Bearer` 解析 JWT，验签后注入 `Zz-Account` 头给下游；**浏览器 WebSocket API 不能设置自定义请求头**，也没有现成的 WS 鉴权路径。
- 业务规范（`io-zz-be/AGENT.md`）要求：全部 HTTP 接口 POST + `@RequestBody`、请求/返回模型定义在 Service 接口内、写操作带 `WebOperator`、**实际变更发事件**、校验用 `Zssert`、表结构变更打印迁移 DDL。`docs/vibe` 已说明 SSE / WebSocket 不走统一响应信封，但鉴权与租户隔离仍必须成立。
- box-im 的事实架构是：`im-platform`（Spring Boot 3.3 / Java 17，HTTP 业务）+ `im-server`（Netty 独立进程 8878，只推送）+ `im-client`（Redis List 伪 MQ 按 serverId 分队列）+ 9 张表，并带有多云对象存储、敏感词、WebRTC、uniapp 多端。对内部简版明显过重，且技术栈版本与本项目（Java 25 / Spring Boot 4.1）不一致。
- 已有可复用底座：`OssApi.putByteObject` / `getObjectUrls`（`zz-infra-api`）、`AccountApi.list`（`zz-iam-api`）、`@JobWatcher` 分布式定时任务（SNS 的 `FanSyncJob` 已在用）。`AccountApi` 的声明式调用经 `RequestHeaderInterceptor` 透传 `Zz-Account`，IAM 侧 `DataIsolationContextInterceptor` + MyBatis 租户插件会把 `iam_account` 查询限定在调用者 `tenant_id`，因此不需要改 IAM 契约即可挡住跨租户账号（查不到即拒绝）。

**可行性结论：可行。** WebSocket 首版经过网关新增的 `/sns/im/ws` 路由（`ws://` + `StripPrefix=1` + 匿名放行），浏览器无法设置 `Authorization` 头的问题由一次性 ticket 解决；剩余待验证的是 ticket、OSS 上传与消息清理任务，且不需要改 IAM 契约。单实例部署已确认（当前无生产环境），不作为风险。

## 架构图

```mermaid
flowchart LR
  subgraph FE["web-antd"]
    UI["views/sns/im<br/>api/sns/im.ts"]
    WS["WS 单例封装<br/>心跳 · 重连 · cmd 分发"]
  end

  subgraph GW["zz-gateway · WebFlux"]
    R1["/sns/im/** → HTTP<br/>Authorization 校验"]
    R2["/sns/im/ws → ws://<br/>握手路径匿名放行"]
  end

  subgraph SNS["zz-sns-server :8101 · io.zz.sns.im"]
    C["ImController<br/>POST + @RequestBody"]
    H["ImWebSocketHandler<br/>session 属性取身份"]
    S["ImService<br/>租户校验 · 幂等 · 撤回/删除 · 事件"]
    M["内存注册表<br/>accountId → sessions"]
    T["WsTicketService<br/>一次性 ticket"]
    J["消息清理任务<br/>@JobWatcher"]
  end

  subgraph ST["存储"]
    DB[("MySQL zz_sns<br/>sns_im_* 6 张表")]
    RDS[("Redis<br/>ws ticket · TTL 60s")]
  end

  IAM["zz-iam-server<br/>AccountApi.list<br/>（租户自动过滤）"]
  INFRA["zz-infra-server<br/>OssApi"]
  EXT["io.zz.sns.external<br/>平台粉丝私信<br/>（互不影响）"]

  UI --> R1 --> C
  WS -->|"ws(s)://gateway/sns/im/ws?ticket"| R2 --> H
  C --> S
  H --> M
  H --> T
  C --> T
  S --> DB
  S --> M
  M -->|"推送 {cmd,data}"| H
  T --> RDS
  S --> IAM
  S --> INFRA
  J --> DB
  EXT -.-> DB
```

```mermaid
erDiagram
  SNS_IM_CONVERSATION ||--o{ SNS_IM_MESSAGE : "消息明细"
  SNS_IM_CONVERSATION ||--o{ SNS_IM_CONVERSATION_READ : "每账号已读水位"
  SNS_IM_CONVERSATION ||--o{ SNS_IM_MESSAGE_DELETION : "按消息/按会话删除水位"
  SNS_IM_GROUP ||--o{ SNS_IM_GROUP_MEMBER : "群成员（上限 10）"
  SNS_IM_GROUP ||--o| SNS_IM_CONVERSATION : "群会话"
```

## 决策

### 1. 服务边界与命名

- **不新建服务、不新建 Maven 模块**。在 `zz-server-sns/server` 内新增 `io.zz.sns.im` 包，与 `io.zz.sns.external` 平级；`zz-server-sns/api` 首版保持为空（IM 只在 web 端使用，无跨服务契约需求）。
- HTTP 接口前缀 `/im/**`，经网关后为 `/sns/im/**`；WS 握手经网关 `/sns/im/ws`（`ws://` 路由 + `StripPrefix=1` 后为 `/im/ws`），**经过网关、握手身份由 SNS 侧校验 ticket**；表名统一 `sns_im_*`，与 `sns_external_*` 严格隔离。
- 依赖增加 `spring-boot-starter-websocket`（版本由 Spring Boot BOM 管理）、`zz-iam-api`（`AccountApi`）、`zz-infra-api`（`OssApi`）。**不引入 Netty、STOMP、RocketMQ**。使用 Spring 的 `TextWebSocketHandler` + Jackson，帧格式沿用 box-im 的 `{"cmd": int, "data": object}`。`IoSnsApplication` 已有 `@ImportHttpServices(basePackages = "io.zz")`，两个声明式客户端无需额外注册。

### 2. 账号与身份：直接复用 IAM `account`

- **不建 `im_user` 表**。发送者就是 `ZzAccount.aid`（IAM `account_id`）；隔离维度只有 `tenant_id = ZzAccount.tid`，**与门店 / `store_id` 无关**——ADR-0014 已明确 `store_id` 是履约门店、不参与租户隔离。**不支持跨租户聊天**，任何跨租户会话 / 群 / 推送直接拒绝。
- 写消息仍走 HTTP：网关注入 `Zz-Account` → `ZzContextInterceptor` → `WebOperatorResolver` 得到 `WebOperator`；`sender_id = operator.getOperatorId()`，`sender_name = operator.getOperatorName()` 作为消息快照落库，读消息时不必再调 IAM。
- 展示联系人姓名 / 部门时，用 `AccountApi.list(ids)` 按 ID 批量补齐。**全库账号关键词搜索首版不做，列为后续待实现点**；首版联系人来源是「最近会话 + 指定 accountId 添加」。
- **跨租户校验靠租户插件而非契约字段**：`AccountApi.list` 经 `RequestHeaderInterceptor` 透传当前 `Zz-Account`，IAM 的 `DataIsolationContextInterceptor` 初始化租户上下文，MyBatis 租户插件把 `iam_account` 查询限定在调用者 `tenant_id`；传入其它租户的 `accountId` 会查不到，按 `ResultCode.ENTITY_NOT_FOUND` / `INVALID_PARAMS` 拒绝。创建单聊会话、拉人入群前统一用 `AccountApi.list` 校验目标账号存在，不能只依赖前端不展示。**禁止在 WS Handler / `@JobWatcher` 线程无上下文直接调 `AccountApi`**（会退化为 `-1` 租户）；如确需调用，先 `DataIsolationContext.init(tenantId)` 并在结束时清理。
- **WS Handler 不读 `ZzContext` ThreadLocal**：握手成功后把身份存入 `WebSocketSession.getAttributes()`，后续所有帧从 session 取 `accountId` / `tenantId`。

### 3. WebSocket 握手鉴权（关键决策）

浏览器 `new WebSocket(url)` 只能带 URL 和子协议，不能带 `Authorization`；JWT 直接放 query 会进访问日志与浏览器历史。采用**一次性 ticket 换票**：

1. 前端先调普通接口 `POST /sns/im/ws-ticket`（带 `Authorization`，走现有网关鉴权），后端生成 UUID ticket，把当前 `ZzAccount`（含 `aid`/`tid`/`nn`）写入 Redis `sns:im:ws:ticket:{ticket}`，TTL 60 秒，一次性消费（`GETDEL`）。
2. 前端连接 `ws(s)://<gateway>/sns/im/ws?ticket={ticket}`，**经过网关**；每次重连都重新换票。
3. 网关新增独立 WS 路由 `sns-server-ws`：`uri: ws://127.0.0.1:8101`、`Path=/sns/im/ws`、`StripPrefix=1`，放在通用 `/sns/**` 路由之前；同时把 `/sns/im/ws` 加入 `ignore-auth-paths`（该列表**全量覆盖**，必须写全）。握手身份由业务侧校验 ticket，不依赖网关注入的 `Zz-Account` 头。本地 `application-local.yaml` 与配置中心的路由 / 匿名路径都要同步。
4. `HandshakeInterceptor` 校验 ticket 存在且未过期、校验 `Origin` 白名单，把 `ZzAccount` 放入 session attributes；失败直接拒绝握手。ticket 消费后立即删除，重放无效。
5. 同一账号允许多个 session（多标签页 / 多端），推送时遍历全部 session；推送前必须校验目标消息的 `tenant_id` 与 session 的 `tenantId` 一致，禁止跨租户推送。断线 / 异常关闭时**必须从注册表移除 session**，避免向死连接推送与内存泄漏。
6. WS 地址由前端构建期变量 `import.meta.env.VITE_SNS_IM_WS_URL` 配置（沿用现有前端配置方式，**不另建运行时配置机制**）：本地 `ws://localhost:8090/sns/im/ws`，部署环境填网关对外地址并用 `wss://`，TLS 在网关 / 负载均衡侧终止。

### 4. 消息链路

- **发送走 HTTP，不走 WS**：`POST /im/message/upsert` → 校验会话参与方与租户 → 按 `(tenant_id, sender_id, client_msg_id)` 幂等 → 落库 → 从内存注册表找到在线 session 推送。这样与「全部业务接口 POST + `@RequestBody`」铁律一致，WS 只负责出站推送与心跳，业务逻辑只有一份。
- 命令字沿用 box-im 语义：`1` 心跳、`3` 私聊消息、`4` 群聊消息、`5` 系统提示、`10` 撤回提示、`11` 已读、`12` 回执。入站只接受心跳与已读确认；发送 / 撤回 / 删除一律 HTTP。
- **在线直推，离线不推**。客户端上线后调 `POST /im/message/sync`，按 `id > cursor` 拉取，**默认只拉最近 30 天且最多 500 条**（配置可改）；更早的消息走后续历史分页接口。查询必须套用 `sns_im_message_deletion` 水位，并过滤被撤回的原消息，保证「删了拉不到、撤回了看不到」。不建离线消息表。
- 心跳：客户端每 20~30 秒发 `{"cmd":1}`，服务端回显；服务端空闲 90 秒关闭连接，客户端指数退避重连并换票。
- **已读 / 回执 / 撤销已读**（box-im 有对应能力）：`POST /im/conversation/read` 推进 `sns_im_conversation_read.last_read_message_id`，同时把推进前的水位存入 `previous_read_message_id`；`POST /im/conversation/unread` 回退到该水位，实现「撤销已读 / 标记未读」，单聊与群聊共用同一语义。未读数 = `id > last_read_message_id` 且 `sender_id != 自己`，并套用删除水位与撤回过滤。消息列表按各参与方的会话水位回填 `readCount / unreadCount` 给消息发送者：单聊显示「已读 / 未读」，群聊显示「已读 N · 未读 M」（参考飞书），**不做逐人 `receipt_ok` 明细**。
- **撤回**（box-im 有）：单聊与群聊均支持，发送者可在发出后 **5 分钟**内撤回；原消息不修改（保持 append-only），追加一条 `msg_type = RECALL` 的消息，`content` JSON（`RecallContent`）带 `recallOf = 原消息 id` 与撤回提示文案，前端据此隐藏原消息。超出时间窗或非发送者按 `Zssert` / `ResultCode.INVALID_PARAMS` 拒绝。若原消息已被清理任务删除，前端按 `recallOf` 找不到目标时只展示提示文案，不报错。
- **删除**（box-im 有 `im_message_deletion`）：只写 `sns_im_message_deletion` 水位记录（`DELETE_MESSAGE` / `DELETE_CHAT`），**不物理删消息**，仅对自己隐藏；对方会话不受影响。
- **首版不做投递状态**：box-im 的 `PENDING` / `DELIVERED` / `READED` / `RECALL` 状态列不进表结构，WS 是 best-effort 通知，DB 是唯一真源；前端只展示「已读 / 未读」，不展示「已送达」，消息丢失由离线拉取补偿。

### 5. 数据模型

表脚本追加到 `zz-server-sns/server/src/test/resources/mysql/sns.sql`（全新建库基线）。新增表把对应 `CREATE TABLE` 同时作为存量库迁移 DDL 打印；后续任何结构变更按 `io-zz-be/AGENT.md` §2 #12 打印 `ALTER TABLE`。实体按 `docs/vibe/rules/be/zz-persistence.mdc` 继承对应基类，消息表为 append-only，**不建 `modifier*` 列**。

| 表 | 职责与关键列 |
| --- | --- |
| `sns_im_conversation` | 会话：`tenant_id`、`type`（`PRIVATE` / `GROUP`）、私聊双方 `account_id`（归一化）/ 群聊 `group_id`、`last_message_id`、`last_message_time`；唯一键保证同租户同参与方只有一条会话 |
| `sns_im_message` | append-only 消息：`tenant_id`、`conversation_id`、`sender_id` + `sender_name` 快照、`receiver_id`、`msg_type`、`content` JSON、`client_msg_id`、`send_time`。**`content` 结构由 `MsgType#getContentClass()` 决定**，每种类型一个明确实体类（`io.zz.sns.im.entity.content.*`）：`TEXT`→`TextContent{text}`、`IMAGE`→`ImageContent{fileKey,url,previewUrl,fileName,fileSize,md5,width,height}`、`FILE`→`FileContent{fileKey,url,...}`、`AUDIO`→`AudioContent{...,duration}`、`VIDEO`→`VideoContent{...,duration,width,height}`、`LINK`→`LinkContent{url,title,description}`、`LOCATION`→`LocationContent{lat,lng,address}`、`SYSTEM`→`SystemContent{tip}`、`RECALL`→`RecallContent{recallOf,tip}`。沿用 `PayChannel.config` / `Account.config` 范式：实体存 `Map<String,Object>` + `Jackson3TypeHandler`，`typedContent()` 按需反序列化，发送前按类型 `check()`；基类 `ext` 仅作通用扩展，不承载业务内容。**唯一键 `(tenant_id, sender_id, client_msg_id)`** 做幂等；`id` 自增即拉取游标；**无 `status` 列**。`SYSTEM` / `RECALL` 只由服务端生成 |
| `sns_im_group` | 群主档：`name`、`owner_id`、`notice`、`status`、`muted`（全员禁言）、`version`；成员上限固定 10，`version` 用于并发入群与成员变更 CAS |
| `sns_im_group_member` | 群成员：`group_id`、`account_id`、`join_time`、`status`、`mute_until`（个人禁言到期）；拉人 / 加入时校验在群成员数 < 10 |
| `sns_im_conversation_read` | 每会话每账号已读水位：`conversation_id`、`account_id`、`last_read_message_id`、`previous_read_message_id`（撤销已读回退用，upsert） |
| `sns_im_message_deletion` | append-only 删除水位：`tenant_id`、账号、会话、`message_id`（按会话删除时记最大 id）、`delete_type`（`MESSAGE` / `CHAT`） |

- **群 10 人上限的并发控制**：仅靠 Service 层 `count < 10` 会被并发拉人击穿；入群前先按 `group_id` 加 Redis 锁或走 `sns_im_group.version` CAS（`where id = ? and version = ?`），锁内二次计数后再写 `sns_im_group_member`，影响 0 行时返回「群成员已满，请刷新后重试」。
- **删除水位与撤回必须进入所有消息查询链路**：`message/page`、`message/sync`、`conversation/read` 统一套用同一套过滤规则，禁止只在某个接口单点实现。
- 明确**不建**：`im_user`（用 IAM account）、`im_friend`（企业内部用账号 / 部门，不做好友关系）、`im_file_info`（文件元信息进对应消息类型的 `content` 实体，主档在 OSS）、`im_sensitive_word`、`im_session`（在线状态只在内存）。所有查询入口先按 `tenant_id` 过滤；子表查询必须先经父会话 / 父群校验归属。

### 6. 领域事件

遵循 `io-zz-be/AGENT.md` §2 #9，在 `io.zz.sns.im.event.inner` 下按 SNS 现有 `external/event/inner/` 范式（`XxxEventCode` + `EventPayload` + `EventHandler`）落地：

- 消息发送成功发 `ImMessageSent`（payload 带消息 id、会话 id、发送者、消息类型）；撤回与删除水位变更各发一条事件。
- 群创建 / 成员变更（入群、退群、人数满被拒不发）发 `ImGroupUpserted`，payload 带群 id 与变更成员 id 集合。
- **payload 禁止写文件明文 URL、预览地址、文件内容或令牌**；文件消息事件只带 `fileKey` 与 `msg_type`。事件用于审计与后续扩展，不用于 WS 推送（推送仍走内存注册表）。

### 7. 文件与 OSS

- **复用 `OssApi`，不自建文件服务、不建 `im_file_info`**。上传用 `OssApi.putByteObject(UploadByteReq)`（JSON + base64 字节，声明式客户端不支持 multipart），`bizType = "chat"`，`bizNo = conversationId`，**必须传 `fileSize`**；返回 `fileKey` / `url` / `md5`。
- 消息表 `msg_type` 区分 `IMAGE` / `FILE` / `AUDIO` / `VIDEO`，各自的内容实体放文件名、大小、`md5`、`fileKey` / `url`、时长 / 尺寸。**不持久化带签名的预览地址**，展示时按批量 `OssApi.getObjectUrls` 换取临时可访问 URL。
- 上传限制：单文件默认上限 **20MB**（可配），只允许常见图片 / 文档 MIME（清单在实现时配置），Service 层前置校验；base64 编码会让请求体膨胀约 1/3，前端对大文件要提示，**分片上传不做**。
- 不接多云存储抽象（本地 / MinIO / 阿里 OSS 由 infra 配置决定），IM 侧只认 `OssApi`。
- `OssApi` 当前没有删除对象接口，因此消息清理与用户删除**只清 DB 记录 / 水位，不删 OSS 对象**；文件生命周期交由 infra 侧统一治理。

### 8. 消息清理与保留

- 保留期**配置为 365 天**（`io.zz.sns.im.retention-days`，可按需调大），远长于 box-im 的「离线消息只拉最近 1 个月」窗口；超期消息才进入清理。
- 复用 SNS 已有的 `@JobWatcher`（与 `FanSyncJob` 同款分布式任务注解，**不引入 `@EnableScheduling`**），每日一次、按 `id` 游标分批（每轮上限 1000 条）物理删除 `sns_im_message` 超期行，避免长事务；任务上下文保存断点，删完一轮再推进。
- **Job 没有登录 / 租户上下文**：必须显式用 `CrossTenantQuery.call(...)` 绕过租户插件，再按 `tenant_id` 分批扫描，既不能被拦截器限制成空查询，也不能只按 `id < cutoff` 全表删。
- 清理只删消息明细；`sns_im_conversation` 的 last 消息快照、`sns_im_conversation_read` 水位、`sns_im_message_deletion` 水位保留（它们是纯游标，不影响正确性）。`RECALL` 提示消息可能引用已清理的原消息，前端按上一节的容错规则处理。
- 不做归档表 / 冷存储；如需审计留痕，后续另开决策。

### 9. 首版范围与不做

**做**：同租户内单聊 + 群聊（**群人数上限 10**，含并发保护）、文本 / 图片 / 文件 / 语音 / 视频（附件走 `OssApi`，按类型用内容实体校验 `content`）/ 链接卡片 / 位置卡片、在线推送、上线后离线拉取（近 30 天 / 500 条）、已读与回执（飞书式已读人数展示 + 撤销已读）、单聊与群聊 5 分钟内撤回、按消息 / 按会话删除、365 天消息清理、心跳重连、领域事件、联系人取「最近会话 + 指定 accountId 添加」。前端聊天页参考 box-im 的会话栏 + 消息气泡 + 输入工具栏形态，表情按 box-im 做法作为 `TextContent.text` 中的 `[微笑]` 占位符渲染，不新增消息类型。

**不做**：WebRTC 音视频通话（语音 / 视频只是可播放的消息附件）、敏感词、群角色与 @、群内逐人已读回执、投递状态、分片上传、群解散 / 空群清理（群主不可退群，见 §11）、跨租户聊天、多节点集群、uniapp、本地 IndexedDB、**全库账号关键词搜索（后续待实现）**。

### 10. 前端落点

在 `apps/web-antd` 内扩展，不新建 app：`src/api/sns/im.ts`（HTTP 接口、换票、文件上传）、`src/views/sns/im/index.vue` + `components/`（聊天页，参考 box-im 的 260px 会话栏、头像 + 昵称 + 气泡、居中时间/撤回提示、按类型渲染图片/文件/语音/视频/链接/位置、输入工具栏含表情/图片/文件/语音/视频/链接/位置、消息项只保留撤回不含复制/删除，含群成员上限提示）、复用公共组件 `src/components/map-picker/MapPicker.vue` 选点、新增只读公共组件 `MapViewer.vue` 回显位置（共用 `amap.ts` 脚本加载器与现有 `VITE_GLOB_AMAP_KEY`，未配置 Key 时降级文本 + 高德链接）；Pinia store 存会话与消息（不引 IndexedDB）、WS 单例封装负责心跳 / 重连 / `cmd` 分发 / 按 id 去重，WS 地址用 `import.meta.env.VITE_SNS_IM_WS_URL` 配置（本地缺省回落到 Vite 代理 `/api/sns/im/ws`）并经网关 `/sns/im/ws`。菜单在 `src/router/sns-menus.ts` 登记 `/sns/im`，并在 `iam_resource` 补权限与授权 ADMIN（参照 `io-zz-fe/AGENT.md` §13）。现有菜单里「私信管理」是平台粉丝私信，新菜单建议叫「内部消息」以免混淆。

**接口权限范围**：IM 的 HTTP / WS 接口只要求**已登录**（网关验 token，握手验 ticket），不做角色级拦截；菜单可见性由 `iam_resource` 控制。若后续要按角色限制使用，另加权限点与网关侧校验，不在首版范围。

### 11. 群聊设置增强（2026-12-01 决策）

参考 box-im 的 `group-info` 形态，把群聊右上角入口与单聊统一为「⋯」设置侧栏，群聊新增：群员管理、消息免打扰、会话置顶、全员禁言、成员禁言、清空聊天记录、退出群聊。

- **免打扰 / 置顶仍存 `sns_im_conversation_setting`**：该表由「单聊专用」改为单聊 / 群聊共用；`blocked` / `remark` 仍仅对单聊有效，服务端对群会话传入这两项直接 `INVALID_PARAMS`。按 `(conversation_id, account_id)` 隔离，与 box-im 的 `im_group_member.is_dnd/is_top` 语义等价，但不污染成员主档。
- **禁言分两级**：群主档 `sns_im_group.muted` 控制全员禁言（开启后仅群主可发言）；成员档 `sns_im_group_member.mute_until` 控制个人禁言，前端按 10 分钟 / 1 小时 / 1 天 / 永久四档下发，服务端换算为到期时间。发送走 HTTP 时在 `ImMessageServiceImpl#send` 统一校验，系统生成的 `SYSTEM` / `RECALL` 消息不受禁言影响。box-im 只有管理员维度的整群封禁（`is_banned`，无时限），本项目按自身权限模型扩展为群主可操作的成员级禁言。
- **群员管理**：沿用 10 人上限与 `version` CAS；群主可添加 / 移除成员、设置或解除个人禁言，不能移除 / 禁言群主，也不能对自己操作。成员列表仍为 `sns_im_group_member` 的 `JOINED` 行，重新入群清掉旧禁言。
- **退出群聊**：普通成员软删为 `GroupMember.Status.QUIT`（不物理删），群主不可退出（与 box-im 一致，群解散仍不做）。会话列表按当前账号在群状态过滤，退群 / 被移除后不再展示该群会话；消息读取链路同步校验成员身份，防止退群后凭会话 ID 继续拉取。
- **清空聊天记录**：由单聊扩展为单聊 / 群聊共用，仍只写当前账号的 `CHAT` 删除水位，不影响他人。
- **系统提示**：成员移除 / 退群 / 禁言变更由 `IM_GROUP_MEMBERS_CHANGED` 事件带 `tip`，事件消费侧落一条 `SYSTEM` 消息（cmd 5）并走内存注册表推送；失败只记日志，不回滚主流程。
- **会话上下文**：`ConversationDTO` 增加 `groupOwnerId` / `groupMuted` / `memberMuteUntil` 三个非表字段，在会话列表装配时回填，前端无需为每会话额外请求群详情。

## 后果

正向：

- 复用 SNS 服务与前端骨架、IAM 账号与网关鉴权、infra 的 OSS 与定时 Job 能力，首版改动集中在一个服务内；
- WS 只做推送、业务仍走 POST，规范冲突面最小；DB 是唯一真源，消息可靠性能靠离线拉取兜底；
- 一次性 ticket 避免把长期 JWT 暴露在 URL，也避免了改网关鉴权逻辑；WS 只新增一条网关路由并匿名放行握手路径，不改变现有鉴权体系；
- 撤回 / 删除 / 已读对齐 box-im 语义，表结构与 box-im 的关键字段（`id`、`client_msg_id`、`sender_id`、`conversation_id`）保持一致，未来若真要拆独立 im-server，数据层可平滑迁移；
- 单实例已确认无生产环境压力，内存会话表是最简单可工作的方案。

代价与约束：

- **单实例约束**：在线会话表在内存，将来多副本部署会导致推送丢失；扩容前必须补 Redis pub/sub 或 STOMP broker relay。
- WS 经过网关需要新增路由并调整匿名路径列表（`ignore-auth-paths` 全量覆盖），本地与配置中心需同步；漏改会导致握手被 `TOKEN_EXPIRED` 拦掉。
- **跨租户校验依赖调用链上的租户上下文**：HTTP 请求线程可用（网关注入 `Zz-Account` → `ZzContext` → `RequestHeaderInterceptor` 透传）；WS Handler / Job 线程必须先 `DataIsolationContext.init(tenantId)` 再调 `AccountApi`。
- 重连要重新换票，弱网下会多一次 HTTP 往返；ticket TTL 与时钟偏差要留余量。
- 撤回采用「追加提示消息 + 前端隐藏原消息」而不是改原行，比 box-im 多一层前端逻辑，但保住了消息表 append-only。
- 删除是本地水位，不做消息物理删除；OSS 对象在消息清理后仍会留存，依赖 infra 侧治理。
- 姓名是发送时快照，账号改名后历史消息仍显示旧名；首版接受。
- 离线拉取只有近 30 天 / 500 条，历史分页接口未做；超过 365 天清理窗口的历史消息不可恢复，保留期配置应在上线前确认。
- 不做投递状态与分片上传，大文件体验受限（20MB 上限）。

## 实施前可行性验证清单

1. 浏览器连 `ws://localhost:8090/sns/im/ws` 验证网关 WS 路由 + `StripPrefix=1` + 匿名放行能把握手透传到 SNS 的 `/im/ws`。
2. 验证 `spring-boot-starter-websocket` 与现有 Servlet `web-support-lib` 配置共存，且不破坏 `ZzContextInterceptor`。
3. 验证 ticket 的 TTL、一次性消费、并发重连与重放拒绝。
4. 验证 `AccountApi.list` 在 HTTP 请求链路中透传 `Zz-Account` 并按租户过滤，用其它租户 `accountId` 建会话 / 拉群被拒绝；验证 WS / Job 线程无上下文时禁止直调。
5. 验证群 10 人上限的并发拉人（锁 / CAS 生效，不会超员）。
6. 验证删除水位与撤回在 `page` / `sync` / `read` 三处查询都生效，不会出现「删了还能拉到」。
7. 验证消息发送 / 撤回 / 群成员变更事件能发出，且 payload 不含文件 URL / 预览地址。
8. 验证 `OssApi.putByteObject` / `getObjectUrls` 从 SNS 服务声明式调用可通（`bizType = chat`），并验证 20MB / MIME 前置校验。
9. 验证 `@JobWatcher` 清理任务的小批量游标推进、`CrossTenantQuery` 绕过租户插件后不会误删。
10. 当前无生产环境，按单实例实现；将来多副本时再补 Redis pub/sub。

## 备选方案

1. **照搬 box-im：独立 `zz-server-im` + Netty + Redis List 队列 + 多节点路由**。隔离和扩展性更好，但运维多一个服务、版本栈不一致、首版用不到集群能力。已否决。
2. **SSE 单向推送**。实现最简单，但发送仍需 HTTP，且 SSE 不适合高频双向聊天与多端状态。已否决。
3. **把 JWT 直接放在 WS URL query**。改动最小，但令牌会进日志 / 历史 / 代理记录，安全风险不可接受。已否决。
4. **STOMP over WebSocket**。有现成目的地订阅模型，但引入额外协议层与消息代理概念，对简版收益不足。已否决。
5. **前端绕过网关直连 `8101` 的 WS**。省掉网关改动，代价是暴露内部端口、脱离统一路由与日志。已否决，首版改回经过网关。
6. **文件存本地盘 / 自建文件表**。与现有 OSS 能力重复，且不利于扩容。已否决。
7. **构建期 Vite 变量改成运行时配置下发**。更灵活，但前端目前没有该机制，首版不为此新增基础设施。已否决。

## 已确认口径与后续待实现

已确认（2026-11-30）：

1. **不做跨租户**；隔离维度只有 `tenant_id`，与门店 / `store_id` 无关；靠租户插件 + 透传的 `Zz-Account` 过滤 `AccountApi` 查询，不改 IAM 契约。
2. **首版包含群聊**，人数上限 10，拉人 / 加入时服务端强校验并做并发保护。
3. **首版支持文件**，复用 `OssApi`，不自建文件存储；单文件 20MB、MIME 白名单，不做分片。
4. **按单实例实现**，当前没有生产环境压力；多副本推送留作后续演进。
5. **增加消息清理**，保留期 365 天（可配），按批次游标删除。
6. 全库账号关键词搜索**后续待实现**（需先给 IAM 增加查询契约）。
7. box-im 中已有的**已读 / 回执、撤回、按消息 / 按会话删除**纳入首版；box-im 没有的能力（如群内逐人 `receipt_ok` 之外的复杂状态）一律不做。
8. **WS 首版经过网关 `/sns/im/ws`**（新增 `ws://` 路由 + `StripPrefix=1` + 匿名放行），握手身份由 SNS 侧校验 ticket；网关 WS 路由改动首版即落地。
9. IM 接口只要求登录态，不做角色级拦截；菜单权限由 `iam_resource` 控制。
10. 不做投递状态、群解散 / 空群清理；WS 地址走 `import.meta.env.VITE_SNS_IM_WS_URL`，生产用 `wss`。普通成员退群、群主禁言与群员管理见 §11（2026-12-01 补充确认）。
