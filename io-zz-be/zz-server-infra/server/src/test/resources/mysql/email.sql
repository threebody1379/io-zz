CREATE TABLE `email_provider`
(
    `id`          bigint unsigned primary key auto_increment,
    `name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '配置名称（展示用）',
    `code`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '供应商编码（唯一键，email_rule.provider_code 引用它）',
    `bean`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '实现 Provider 接口的 Spring Bean 名称，如 defaultProvider / dummyProvider',
    `config`      TEXT NULL COMMENT '供应商配置（JSON 字符串；按不同 provider 解析，如 SMTP host/user/password 或阿里云 SMTP）',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `email_provider_code` (`code`)
) COMMENT ='邮件供应商配置';

CREATE TABLE `email_rule`
(
    `id`                 bigint unsigned primary key auto_increment,
    `name`               VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '规则名称（展示用）',
    `code`               VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '规则编码（唯一键；调用方入参 emailParam.code 对应此字段）',
    `default_subject`    VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '默认主题（调用方未传 subject 时使用）',
    `provider_code`      VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '使用的邮件供应商编码（对应 sys_email_provider.code）',
    `default_recipients` VARCHAR(2048) NOT NULL DEFAULT '' COMMENT '默认收件人（逗号分隔邮箱；调用方未传 recipients 时使用）',
    `content_builder`    VARCHAR(128)  NOT NULL DEFAULT 'simpleBuilder' COMMENT '内容构建 Bean 名称：simpleBuilder / freemarkerBuilder / pathFreemarkerBuilder',
    `template_content`   MEDIUMTEXT NULL COMMENT '模板内容（freemarker / 纯文本模板，具体语义由 content_builder 决定）',
    `priority`           INT           NOT NULL DEFAULT 100 COMMENT '优先级（预留，数值越小优先级越高）',
    `status`             VARCHAR(32)   NOT NULL DEFAULT 'ENABLED' COMMENT '规则状态：PENDING / ENABLED / DISABLED',
    `limit_rule`         JSON          NULL COMMENT '发送限制规则（JSON；如发送窗口期/同一接收方次数上限），为空表示不限流',

    `tenant_id`          bigint not null default 0 comment '租户',

    `feature`            bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`                json null comment '额外信息, 使用json便于查询',
    `creator_id`         bigint        not null comment '创建者id',
    `creator`            varchar(64)   not null comment '创建者',
    `create_time`        datetime(3)         not null default current_timestamp(3),
    `modifier_id`        bigint null comment '更新者id',
    `modifier`           varchar(64) null comment '更新者',
    `modify_time`        datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `email_rule_code` (`code`)
) COMMENT ='邮件规则配置';


CREATE TABLE `email_log`
(
    `id`          bigint unsigned primary key auto_increment,
    `rule_id`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联的规则ID（冗余，便于追溯）',
    `rule_code`   VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '关联的规则编码（冗余，便于追溯）',
    `subject`     VARCHAR(512)  NOT NULL DEFAULT '' COMMENT '邮件主题',
    `recipients`  VARCHAR(2048) NOT NULL DEFAULT '' COMMENT '收件人列表（逗号分隔明文邮箱）',
    `cc_mails`    VARCHAR(2048) NOT NULL DEFAULT '' COMMENT '抄送人列表（逗号分隔明文邮箱）',
    `content`     MEDIUMTEXT NULL COMMENT '渲染后的邮件正文（HTML 或 TEXT）',
    `params`      JSON NULL COMMENT '业务参数',
    `attachments` JSON NULL COMMENT '附件数组列表（元素 {fileName, content(base64)}；）',
    `status`      VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT '发送状态：PENDING / SENDING / SENT / FAILED',
    `biz_type`    VARCHAR(16)   NOT NULL DEFAULT '' COMMENT '业务类型',
    `biz_no`      VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '业务单号',


    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    KEY           `idx_email_log_rule_id` (`rule_id`)
) COMMENT ='邮件发送日志';
