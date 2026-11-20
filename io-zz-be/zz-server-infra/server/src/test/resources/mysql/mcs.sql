CREATE TABLE `announce`
(
    `id`           bigint unsigned primary key auto_increment,
    `biz_type`     VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '业务分类：业务公告/维护公告/部门公告等',
    `title`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '标题',
    `content`      TEXT NULL COMMENT '内容',
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT 草稿 / PUBLISHED 已发布 / CANCELLED 已撤销',
    `scope`        VARCHAR(16)  NOT NULL DEFAULT 'ALL' COMMENT '可见范围：ALL 全体 / ORG 指定部门 / ACCOUNT 指定账户',
    `scope_ids`    varchar(1024) null comment '可见范围 id 集合（JSON 数组）：ORG 时为部门 id，ACCOUNT 时为账户 id',
    `publish_time` datetime(3) null comment '发布时间：首次发布时写入',
    `expire_time`  datetime(3) null comment '过期时间：为空表示长期有效',
    `priority`     int not null default 100 comment '排序值，越小越靠前（置顶为 0）',

    `tenant_id`    bigint not null default 0 comment '租户',
    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`          json null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint not null comment '创建者id',
    `creator`      varchar(64) not null comment '创建者',
    `create_time`  datetime(3) not null default current_timestamp(3),
    `modifier_id`  bigint null comment '更新者id',
    `modifier`     varchar(64) null comment '更新者',
    `modify_time`  datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_announce_biz_type` (`biz_type`),
    KEY `idx_announce_status` (`status`)
) COMMENT ='公告';

CREATE TABLE `announce_view_log`
(
    `id`            bigint unsigned primary key auto_increment,
    `announce_id`   bigint unsigned not null default 0 comment '所属公告（announce.id）',
    `account_id`    bigint unsigned not null default 0 comment '阅读人账户ID',
    `view_time`     datetime(3) not null default current_timestamp(3) comment '首次阅读时间',

    `tenant_id`     bigint not null default 0 comment '租户',
    `feature`       bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`           json null comment '额外信息, 使用json便于查询',
    `creator_id`    bigint not null comment '创建者id',
    `creator`       varchar(64) not null comment '创建者',
    `create_time`   datetime(3) not null default current_timestamp(3),
    KEY `idx_announce_view_log_announce_id` (`announce_id`),
    KEY `idx_announce_view_log_account_id` (`account_id`),
    UNIQUE KEY `uk_announce_view_log` (`announce_id`, `account_id`, `tenant_id`)
) COMMENT ='公告阅读记录';

-- ----------------------------------------------------------------------------
-- 消息中心：规则 / 消息 / 渠道推送日志
-- 三表均不带 org_id（消息跨部门按收件人 accountId 投递），避免被 org 数据权限插件接管
-- ----------------------------------------------------------------------------
CREATE TABLE `mcs_rule`
(
    `id`                bigint unsigned primary key auto_increment,
    `code`              varchar(64)  NOT NULL DEFAULT '' COMMENT '规则编码：业务方发送消息的唯一标识',
    `name`              varchar(64)  NOT NULL DEFAULT '' COMMENT '规则名称',
    `title`             varchar(128) NOT NULL DEFAULT '' COMMENT '消息标题模板，支持 ${param} 占位（发送时用 StringSubstitutor 渲染）',
    `template_content`  text null comment '消息内容模板，支持 ${param} 占位（发送时用 StringSubstitutor 渲染）',
    `items`             text null comment '渠道配置（JSON 数组）：[{"pushType":"INBOX","ruleCode":"","status":"ENABLE"}]',
    `status`            varchar(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '规则总开关：ENABLE 启用 / DISABLE 禁用',

    `tenant_id`    bigint not null default 0 comment '租户',
    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`          json null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint not null comment '创建者id',
    `creator`      varchar(64) not null comment '创建者',
    `create_time`  datetime(3) not null default current_timestamp(3),
    `modifier_id`  bigint null comment '更新者id',
    `modifier`     varchar(64) null comment '更新者',
    `modify_time`  datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_mcs_rule_code` (`code`, `tenant_id`),
    KEY `idx_mcs_rule_status` (`status`)
) COMMENT ='消息规则';

CREATE TABLE `mcs_msg`
(
    `id`          bigint unsigned primary key auto_increment,
    `mcs_rule_id` bigint unsigned not null default 0 comment '来源消息规则（mcs_rule.id）',
    `account_id`  bigint unsigned not null default 0 comment '收件人账户ID',
    `title`       varchar(128) NOT NULL DEFAULT '' COMMENT '标题（渲染后快照）',
    `params`      text null comment '模板渲染参数（JSON 留档）',
    `content`     text null comment '正文（渲染后快照）',
    `biz_type`    varchar(32)  NOT NULL DEFAULT '' COMMENT '业务分类：如 ANNOUNCE / ORDER / SYSTEM',
    `biz_no`      varchar(64)  NOT NULL DEFAULT '' COMMENT '业务单据号',
    `status`      varchar(16)  NOT NULL DEFAULT 'PENDING' COMMENT '投递处理状态：PENDING 待投递（入库待 SendMcsMsgHandler 处理）/ DONE 渠道投递处理完成（重复消费直接跳过）',

    `tenant_id`    bigint not null default 0 comment '租户',
    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`          json null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint not null comment '创建者id',
    `creator`      varchar(64) not null comment '创建者',
    `create_time`  datetime(3) not null default current_timestamp(3),
    KEY `idx_mcs_msg_account_id` (`account_id`),
    KEY `idx_mcs_msg_rule_id` (`mcs_rule_id`),
    KEY `idx_mcs_msg_biz` (`biz_type`, `biz_no`),
    KEY `idx_mcs_msg_status` (`status`)
) COMMENT ='消息记录';

CREATE TABLE `mcs_msg_log`
(
    `id`          bigint unsigned primary key auto_increment,
    `mcs_msg_id`  bigint unsigned not null default 0 comment '所属消息（mcs_msg.id）',
    `mcs_rule_id` bigint unsigned not null default 0 comment '来源消息规则（冗余快照）',
    `account_id`  bigint unsigned not null default 0 comment '收件人账户ID（冗余快照，便于按账户统计未读数）',
    `push_type`   varchar(16) NOT NULL DEFAULT '' COMMENT '推送渠道：SMS 短信 / INBOX 站内信 / PUSH App推送 / FEI_SHU 飞书',
    `push_time`   datetime(3) null comment '实际推送成功时间：站内信入库即置位，外部渠道由渠道侧回写',
    `status`      varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING 待推送 / PUSHED 已发送 / CONFIRMED 已确认',
    `confirm_time` datetime(3) null comment '确认时间：站内信为账户已读确认时间',

    `tenant_id`    bigint not null default 0 comment '租户',
    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`          json null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint not null comment '创建者id',
    `creator`      varchar(64) not null comment '创建者',
    `create_time`  datetime(3) not null default current_timestamp(3),
    UNIQUE KEY `uk_mcs_msg_log` (`mcs_msg_id`, `push_type`, `tenant_id`),
    KEY `idx_mcs_msg_log_account` (`account_id`, `push_type`, `status`)
) COMMENT ='消息推送日志';
