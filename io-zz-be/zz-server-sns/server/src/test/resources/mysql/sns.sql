-- SNS 建表脚本（全新环境初始化基线；服务尚未发布，暂不含存量迁移语句）
-- 领域模型统一放在 io.zz.sns.external.entity 包（外部社交网络）：
--   io-zz-be/zz-server-sns/server/src/main/java/io/zz/sns/external/entity/
--   8 张表实体，枚举内聚在各自实体中（Platform / AccountType 在 Account，
--   ContentType 在 Article，MessageDirection / MessageType 在 Message 等）
--   sns_external_account / sns_external_account_token / sns_external_fan / sns_external_article
--   sns_external_conversation / sns_external_message / sns_external_analysis_snapshot / sns_external_api_log
--
-- 多平台口径：所有业务表带 platform + account_type；公共列只存跨平台稳定字段，
--   平台差异放 ext / metrics JSON 并按 (platform, accountType) 反序列化强类型扩展；
--   ext 只放非检索字段，需要筛选 / 排序的字段提升为公共列或建专用索引表，不建 JSON 索引。
--
-- 令牌口径：不设 expired_token 字段，过期由 sns_external_account_token.expires_at 绝对时间表达；
--   不经常变化的 app_secret 放 sns_external_account，高频变化的 access_token / refresh_token / cookie
--   放 sns_external_account_token；敏感字段均用 @EncryptField 确定性加密，列宽按密文预留，
--   只支持 = / IN 等值检索，不纳入模糊检索；已失效旧 token 不保留明文。
--
-- 隔离与审计：sns_external_account / sns_external_fan / sns_external_article / sns_external_conversation / sns_external_analysis_snapshot
--   建 tenant_id 并继承租户基类（tenant_id = store_id）。
--   sns_external_account_token 为 1:1 子表，无 tenant_id，继承 UpsertEntity，靠 account_id 隔离；
--   sns_external_message / sns_external_api_log 为 append-only 且无 tenant_id，继承 InsertEntity，
--   靠 conversation_id / account_id 间接隔离。以上三张无 tenant_id 的表以自身为入口查询前
--   必须先经父账号 / 父会话确认归属，防止跨租户越权。
--   sns_external_analysis_snapshot 为 append-only，继承 InsertTenantEntity，不建 modifier* 列。
--
-- 未读口径：sns_external_message 不设 read_status；未读由 sns_external_conversation.last_read_message_id 推导。

CREATE TABLE `sns_external_account`
(
    `id`                  bigint unsigned primary key auto_increment,
    `platform`            varchar(16)   not null default '' comment '平台大类：WECHAT / XIAOHONGSHU',
    `account_type`        varchar(24)   not null default '' comment '账号类型：MINI_PROGRAM / SERVICE_ACCOUNT / OFFICIAL_ACCOUNT / XHS_PERSONAL / XHS_ENTERPRISE',
    `platform_account_id` varchar(128)  not null default '' comment '平台账号ID（微信公众号 appId / 小红书账号 ID）',
    `app_id`              varchar(128)  not null default '' comment '开发信息 appId（可与平台账号ID相同）',
    `app_secret`          varchar(256)  not null default '' comment '应用密钥（加密存储，密文预留长度；不经常变化）',
    `nickname`            varchar(128)  not null default '' comment '账号昵称',
    `avatar_url`          varchar(512)  not null default '' comment '头像地址',
    `status`              varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `config`              json          null comment '非敏感平台差异配置，结构由 account_type 对应的配置类决定（参照 CouponTemplate）；敏感值不得写入',
    `remark`              varchar(512)  null default null comment '备注',

    `tenant_id`   bigint          not null default 0 comment '租户（store_id）',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段；禁止把筛选条件塞进 json 或建 json 索引',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_external_account_tenant_platform_account` (`tenant_id`, `platform`, `account_type`, `platform_account_id`),
    KEY `idx_sns_external_account_tenant_platform_status` (`tenant_id`, `platform`, `status`)
) COMMENT ='SNS 账号主档（不经常变化的配置，高频令牌在 sns_external_account_token）';

CREATE TABLE `sns_external_account_token`
(
    `id`                 bigint unsigned primary key auto_increment,
    `account_id`         bigint unsigned not null comment '所属账号 sns_external_account.id',
    `access_token`       varchar(1024)  not null default '' comment '当前访问令牌（加密存储，密文预留长度）',
    `refresh_token`      varchar(1024)  not null default '' comment '刷新令牌（加密存储；微信应用级 token 为空）',
    `cookie`             varchar(2048)  not null default '' comment '小红书个人号 cookie（加密存储，密文预留长度）',
    `token_type`         varchar(32)    not null default '' comment 'token 类型，如 Bearer',
    `scope`              varchar(512)   not null default '' comment '授权范围',
    `expires_at`         datetime(3)    null default null comment 'access_token 绝对过期时间（已预留 5 分钟 skew）',
    `refresh_expires_at` datetime(3)    null default null comment 'refresh_token 绝对过期时间',
    `status`             varchar(16)    not null default 'VALID' comment '状态：VALID / REFRESH_FAILED / REVOKED',
    `last_refresh_time`  datetime(3)    null default null comment '最近一次刷新时间',
    `last_refresh_error` varchar(512)   null default null comment '最近一次刷新失败原因（脱敏后写入）',
    `version`            int unsigned   not null default 0 comment '乐观锁版本号：刷新写回时 CAS',

    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_external_account_token_account` (`account_id`)
) COMMENT ='SNS 账号运行时令牌（1:1 子表，无 tenant_id，经父账号隔离）';

CREATE TABLE `sns_external_fan`
(
    `id`              bigint unsigned primary key auto_increment,
    `platform`        varchar(16)   not null default '' comment '平台大类',
    `account_id`      bigint unsigned not null comment '所属账号 sns_external_account.id',
    `platform_fan_id` varchar(128)  not null default '' comment '平台粉丝ID（微信 openid / 小红书 userId）',
    `union_id`        varchar(128)  not null default '' comment '跨平台统一ID（微信 unionid；小红书为空）',
    `nickname`        varchar(128)  not null default '' comment '昵称（拉取时快照）',
    `avatar_url`      varchar(512)  not null default '' comment '头像地址（拉取时快照）',
    `follow_time`     datetime(3)   null default null comment '关注时间（平台返回时写入）',
    `status`          varchar(16)   not null default 'FOLLOWED' comment '状态：FOLLOWED / UNFOLLOWED',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '平台差异扩展（笔记数 / 微信分组标签等），只放非检索字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_external_fan_tenant_platform_account_fan` (`tenant_id`, `platform`, `account_id`, `platform_fan_id`),
    KEY `idx_sns_external_fan_tenant_account_status` (`tenant_id`, `account_id`, `status`),
    KEY `idx_sns_external_fan_tenant_union` (`tenant_id`, `union_id`)
) COMMENT ='SNS 粉丝档案（公共列 + 类型化 ext）';

CREATE TABLE `sns_external_article`
(
    `id`                  bigint unsigned primary key auto_increment,
    `platform`            varchar(16)   not null default '' comment '平台大类',
    `account_id`          bigint unsigned not null comment '所属账号 sns_external_account.id',
    `platform_article_id` varchar(128)  null default null comment '平台文章/笔记ID，草稿期为空（允许多个 NULL）',
    `content_type`        varchar(24)   not null default 'TEXT' comment '正文格式：HTML / MARKDOWN / TEXT / XHS_STRUCTURED',
    `title`               varchar(255)  not null default '' comment '标题',
    `content`             longtext      null comment '正文（格式见 content_type）',
    `cover_url`           varchar(512)  not null default '' comment '封面地址',
    `status`              varchar(16)   not null default 'DRAFT' comment '状态：DRAFT / PUBLISHING / PUBLISHED / PUBLISH_FAILED',
    `publish_time`        datetime(3)   null default null comment '平台发布时间',
    `publish_error`       varchar(512)  null default null comment '发布失败原因（脱敏）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '平台差异扩展（小红书图片话题 / 微信 digest、media_id 等），只放非检索字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_external_article_tenant_platform_article` (`tenant_id`, `platform`, `platform_article_id`),
    KEY `idx_sns_external_article_tenant_account_status` (`tenant_id`, `account_id`, `status`)
) COMMENT ='SNS 文章/笔记（草稿 + 发布结果）';

CREATE TABLE `sns_external_conversation`
(
    `id`                       bigint unsigned primary key auto_increment,
    `platform`                 varchar(16)   not null default '' comment '平台大类',
    `account_id`               bigint unsigned not null comment '所属账号 sns_external_account.id',
    `platform_conversation_id` varchar(128)  not null default '' comment '平台会话ID',
    `platform_fan_id`          varchar(128)  not null default '' comment '对端粉丝平台ID',
    `last_message`             varchar(512)  not null default '' comment '最近一条消息摘要（快照，仅展示）',
    `last_message_time`        datetime(3)   null default null comment '最近一条消息时间',
    `last_read_message_id`     varchar(128)  null default null comment '最近已读消息的平台ID，用于推导未读',
    `unread_count`             int unsigned   not null default 0 comment '未读数（缓存，由已读水位推导）',
    `status`                   varchar(16)   not null default 'OPEN' comment '状态：OPEN / CLOSED',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '平台差异扩展，只放非检索字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_external_conversation_tenant_platform_conv` (`tenant_id`, `platform`, `account_id`, `platform_conversation_id`),
    KEY `idx_sns_external_conversation_tenant_account_time` (`tenant_id`, `account_id`, `last_message_time`)
) COMMENT ='SNS 私信会话（仅保留最近消息快照与未读水位）';

CREATE TABLE `sns_external_message`
(
    `id`                  bigint unsigned primary key auto_increment,
    `platform`            varchar(16)   not null default '' comment '平台大类',
    `account_id`          bigint unsigned not null comment '所属账号 sns_external_account.id（冗余，便于按账号拉取）',
    `conversation_id`     bigint unsigned not null comment '所属会话 sns_external_conversation.id',
    `platform_message_id` varchar(128)  null default null comment '平台消息ID（发送中可为空，允许多个 NULL）',
    `direction`           varchar(8)    not null default '' comment '方向：IN 接收 / OUT 发送',
    `message_type`        varchar(16)   not null default 'TEXT' comment '类型：TEXT / IMAGE / VOICE / VIDEO / LINK / EVENT / OTHER',
    `platform_fan_id`     varchar(128)  not null default '' comment '对端粉丝平台ID',
    `content`             text          null comment '消息内容',
    `send_time`           datetime(3)   null default null comment '平台消息时间',

    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '平台原始 payload，只放非检索字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    UNIQUE KEY `uk_sns_external_message_platform_msg` (`platform`, `platform_message_id`),
    KEY `idx_sns_external_message_conversation_send` (`conversation_id`, `send_time`),
    KEY `idx_sns_external_message_account_send` (`account_id`, `send_time`)
) COMMENT ='SNS 消息明细（append-only，无 tenant_id，经父会话隔离；未读由会话维护）';

CREATE TABLE `sns_external_analysis_snapshot`
(
    `id`           bigint unsigned primary key auto_increment,
    `platform`     varchar(16)   not null default '' comment '平台大类',
    `account_id`   bigint unsigned not null comment '所属账号 sns_external_account.id',
    `metric_type`  varchar(24)   not null default '' comment '指标类型：ACCOUNT_OVERVIEW / FAN / ARTICLE / MESSAGE',
    `stat_date`    date          not null comment '指标归属日期',
    `collect_time` datetime(3)   not null default current_timestamp(3) comment '实际采集时间',
    `metrics`      json          null comment '平台原始指标，按 metric_type + platform 强类型解析；不参与筛选/排序',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_sns_external_analysis_tenant_account_metric_date` (`tenant_id`, `account_id`, `metric_type`, `stat_date`),
    KEY `idx_sns_external_analysis_tenant_account_collect` (`tenant_id`, `account_id`, `collect_time`)
) COMMENT ='SNS 分析指标快照（append-only，无实时汇总台账）';

CREATE TABLE `sns_external_api_log`
(
    `id`              bigint unsigned primary key auto_increment,
    `platform`        varchar(16)   not null default '' comment '平台大类',
    `account_id`      bigint unsigned not null comment '所属账号 sns_external_account.id（隔离入口）',
    `api`             varchar(128)  not null default '' comment '平台接口标识，如 fetch_fans / publish_article',
    `request_summary` varchar(512)  not null default '' comment '请求摘要（脱敏）',
    `status`          varchar(16)   not null default '' comment '状态：SUCCESS / FAILURE',
    `cost_ms`         int unsigned  not null default 0 comment '耗时（毫秒）',
    `error`           varchar(1024) null default null comment '错误信息（脱敏）',

    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_sns_external_api_log_account_time` (`account_id`, `create_time`),
    KEY `idx_sns_external_api_log_platform_status` (`platform`, `status`)
) COMMENT ='SNS 第三方调用日志（append-only，无 tenant_id，经父账号隔离）';

-- ============================================================================
-- 内部 IM（ADR-0016）：io.zz.sns.im 域，表前缀 sns_im_，与平台粉丝私信严格隔离。
-- 隔离口径：会话/消息/群/删除水位带 tenant_id；群成员、已读水位为子表，无 tenant_id，
--   查询前必须先经父会话 / 父群校验归属。消息与删除水位 append-only，不建 modifier* 列。
-- 幂等口径：sns_im_message 用 (tenant_id, sender_id, client_msg_id) 联合唯一。
-- 撤回口径：原消息不改，追加 msg_type=RECALL 消息，content JSON 中 recallOf 指向原消息 id。
-- 内容口径：content 为 JSON，结构由 message_type 决定（对应 io.zz.sns.im.entity.content.*）；基类 ext 不承载业务内容。
-- ============================================================================

CREATE TABLE `sns_im_conversation`
(
    `id`                bigint unsigned primary key auto_increment,
    `type`              varchar(16)   not null default '' comment '会话类型：PRIVATE / GROUP',
    `account_a`         bigint        not null default 0 comment '私聊参与方A（归一化较小 account_id）；群聊为 0',
    `account_b`         bigint        not null default 0 comment '私聊参与方B（归一化较大 account_id）；群聊为 0',
    `group_id`          bigint unsigned not null default 0 comment '群聊对应的 sns_im_group.id；私聊为 0',
    `last_message_id`   bigint unsigned not null default 0 comment '最近消息ID快照',
    `last_message_time` datetime(3)    null default null comment '最近消息时间',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_im_conversation_parties` (`tenant_id`, `type`, `account_a`, `account_b`, `group_id`),
    KEY `idx_sns_im_conversation_tenant_time` (`tenant_id`, `last_message_time`)
) COMMENT ='内部 IM 会话（单聊归一化双方；群聊指向群主档）';

CREATE TABLE `sns_im_message`
(
    `id`              bigint unsigned primary key auto_increment,
    `conversation_id` bigint unsigned not null comment '所属会话 sns_im_conversation.id',
    `sender_id`       bigint          not null comment '发送者 IAM account_id',
    `sender_name`     varchar(64)     not null default '' comment '发送时姓名快照',
    `receiver_id`     bigint          not null default 0 comment '单聊接收者 IAM account_id；群聊为 0',
    `message_type`    varchar(16)     not null default 'TEXT' comment 'TEXT / IMAGE / FILE / AUDIO / VIDEO / LINK / LOCATION / SYSTEM / RECALL',
    `content`         json            null comment '内容 JSON，结构由 message_type 决定：TEXT{text} / IMAGE{fileKey,url,previewUrl,fileName,fileSize,md5,width,height} / FILE{fileKey,url,...} / AUDIO{fileKey,url,...,duration} / VIDEO{...,duration,width,height} / LINK{url,title,description} / LOCATION{lat,lng,address} / SYSTEM{tip} / RECALL{recallOf,tip}',
    `quote`           json            null comment '引用快照 JSON：{messageId,senderName,messageType,summary}，由服务端按被引消息生成',
    `client_msg_id`   varchar(64)     not null default '' comment '客户端幂等ID',
    `send_time`       datetime(3)     not null default current_timestamp(3) comment '发送时间',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '基类通用扩展字段，IM 业务内容不使用（内容统一放 content JSON）',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    UNIQUE KEY `uk_sns_im_message_idempotent` (`tenant_id`, `sender_id`, `client_msg_id`),
    KEY `idx_sns_im_message_conversation_id` (`conversation_id`, `id`),
    KEY `idx_sns_im_message_tenant_send` (`tenant_id`, `send_time`)
) COMMENT ='内部 IM 消息明细（append-only，无 status 列；投递状态不做）';

-- 存量库升级（建表脚本已含该列时无需重复执行）：补充引用快照列，历史消息为空不影响展示
-- alter table `sns_im_message`
--     add column `quote` json null comment '引用快照 JSON：{messageId,senderName,messageType,summary}，由服务端按被引消息生成' after `content`;

CREATE TABLE `sns_im_group`
(
    `id`       bigint unsigned primary key auto_increment,
    `name`     varchar(128)  not null default '' comment '群名称',
    `owner_id` bigint         not null comment '群主 IAM account_id',
    `notice`   varchar(512)  not null default '' comment '群公告',
    `status`   varchar(16)   not null default 'ENABLE' comment 'ENABLE / DISABLE',
    `muted`    tinyint(1)     not null default 0 comment '全员禁言：开启后仅群主可发言',
    `version`  int unsigned  not null default 0 comment '聚合乐观锁：入群及成员变更 CAS 防并发覆盖',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_sns_im_group_tenant_status` (`tenant_id`, `status`)
) COMMENT ='内部 IM 群主档（成员上限 10）';

CREATE TABLE `sns_im_group_member`
(
    `id`        bigint unsigned primary key auto_increment,
    `group_id`  bigint unsigned not null comment '所属群 sns_im_group.id（隔离入口）',
    `account_id` bigint         not null comment '群成员 IAM account_id',
    `join_time` datetime(3)     not null default current_timestamp(3) comment '入群时间',
    `status`    varchar(16)     not null default 'JOINED' comment 'JOINED / QUIT',
    `mute_until` datetime(3)    null comment '成员禁言到期时间，NULL 或已过期表示未禁言',

    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_im_group_member` (`group_id`, `account_id`),
    KEY `idx_sns_im_group_member_account` (`account_id`, `status`)
) COMMENT ='内部 IM 群成员（无 tenant_id，经父群隔离；上限 10）';

CREATE TABLE `sns_im_conversation_read`
(
    `id`                  bigint unsigned primary key auto_increment,
    `conversation_id`     bigint unsigned not null comment '所属会话 sns_im_conversation.id（隔离入口）',
    `account_id`          bigint          not null comment 'IAM account_id',
    `last_read_message_id`     bigint unsigned not null default 0 comment '已读水位（纯游标）',
    `previous_read_message_id` bigint unsigned not null default 0 comment '上次推进前的水位，用于撤销已读/标记未读（0 表示回到会话开头）',

    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_im_conversation_read` (`conversation_id`, `account_id`)
) COMMENT ='内部 IM 每会话每账号已读水位（无 tenant_id，经父会话隔离）';

CREATE TABLE `sns_im_conversation_setting`
(
    `id`              bigint unsigned primary key auto_increment,
    `conversation_id` bigint unsigned not null comment '所属会话 sns_im_conversation.id（隔离入口）',
    `account_id`      bigint          not null comment '设置归属 IAM account_id',
    `muted`           tinyint(1)      not null default 0 comment '消息免打扰',
    `pinned`          tinyint(1)      not null default 0 comment '置顶聊天',
    `blocked`         tinyint(1)      not null default 0 comment '加入黑名单：屏蔽对方推送并禁止自己发送',
    `remark`          varchar(128)    not null default '' comment '会话备注，覆盖对端姓名展示',

    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_im_conversation_setting` (`conversation_id`, `account_id`)
) COMMENT ='内部 IM 每会话每账号设置（无 tenant_id，经父会话隔离；单聊/群聊共用，黑名单与备注仅单聊有效）';

CREATE TABLE `sns_im_message_deletion`
(
    `id`              bigint unsigned primary key auto_increment,
    `conversation_id` bigint unsigned not null comment '所属会话 sns_im_conversation.id',
    `account_id`      bigint          not null comment '执行删除的 IAM account_id',
    `message_id`      bigint unsigned not null default 0 comment '按消息删除时为具体消息ID；按会话删除时为最大消息ID水位',
    `delete_type`     varchar(16)     not null default 'MESSAGE' comment 'MESSAGE / CHAT',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_sns_im_message_deletion_account_conv` (`tenant_id`, `account_id`, `conversation_id`),
    KEY `idx_sns_im_message_deletion_conv_msg` (`conversation_id`, `message_id`)
) COMMENT ='内部 IM 删除水位（append-only，只对自己隐藏，不物理删消息）';

CREATE TABLE `sns_im_favorite`
(
    `id`              bigint unsigned primary key auto_increment,
    `account_id`      bigint          not null comment '收藏人 IAM account_id（隔离入口）',
    `message_id`      bigint unsigned not null comment '原消息 sns_im_message.id',
    `conversation_id` bigint unsigned not null comment '原消息所属会话',
    `sender_id`       bigint          not null default 0 comment '原消息发送者',
    `sender_name`     varchar(64)     not null default '' comment '原消息发送者姓名快照',
    `message_type`    varchar(16)     not null default 'TEXT' comment '原消息类型，与 sns_im_message.message_type 一致',
    `content`         json            null comment '原消息内容快照，结构同 sns_im_message.content',
    `send_time`       datetime(3)     null default null comment '原消息发送时间',
    `status`          varchar(16)     not null default 'ENABLE' comment 'ENABLE / DISABLE；取消收藏置 DISABLE 并保留记录',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json            null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_im_favorite_account_msg` (`tenant_id`, `account_id`, `message_id`),
    KEY `idx_sns_im_favorite_account_status` (`tenant_id`, `account_id`, `status`)
) COMMENT ='内部 IM 收藏（按账号隔离，保存消息快照，原消息删除后仍可查看）';

CREATE TABLE `sns_im_message_pin`
(
    `id`              bigint unsigned primary key auto_increment,
    `account_id`      bigint          not null comment '置顶人 IAM account_id（隔离入口）',
    `message_id`      bigint unsigned not null comment '原消息 sns_im_message.id',
    `conversation_id` bigint unsigned not null comment '原消息所属会话',
    `sender_id`       bigint          not null default 0 comment '原消息发送者',
    `sender_name`     varchar(64)     not null default '' comment '原消息发送者姓名快照',
    `message_type`    varchar(16)     not null default 'TEXT' comment '原消息类型，与 sns_im_message.message_type 一致',
    `content`         json            null comment '原消息内容快照，结构同 sns_im_message.content',
    `send_time`       datetime(3)     null default null comment '原消息发送时间',
    `status`          varchar(16)     not null default 'ENABLE' comment 'ENABLE / DISABLE；取消置顶置 DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json            null comment '额外信息，只放非检索扩展字段',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_sns_im_message_pin_account_msg` (`tenant_id`, `account_id`, `message_id`),
    KEY `idx_sns_im_message_pin_account_conv` (`tenant_id`, `account_id`, `conversation_id`)
) COMMENT ='内部 IM 消息置顶（按账号隔离，保存消息快照，原消息删除后仍可查看）';
