-- 验证码规则配置表
CREATE TABLE `captcha_rule`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '规则编码（唯一键，captcha.rule_code 引用它）',
    `type`           VARCHAR(16)  NOT NULL DEFAULT 'SMS' COMMENT '验证码发送通道：SMS / EMAIL',
    `template_code`  VARCHAR(128) NOT NULL DEFAULT '' COMMENT '内容模板编码（SMS 对应 sms_template.code；EMAIL 对应 email_rule.code）',
    `limit_rule`     JSON         NOT NULL COMMENT '发送限制规则（JSON，如发送窗口期/同一接收方次数上限）',
    `status`         VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE 启用 / DISABLE 禁用',
    `digit`          INT          NOT NULL DEFAULT 6 COMMENT '验证码位数',
    `expire_seconds` BIGINT       NOT NULL DEFAULT 300 COMMENT '验证码有效期（秒）',

    `tenant_id`      bigint not null default 0 comment '租户',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`            json null     comment '额外信息, 使用json便于查询',
    `creator_id`     bigint       not null comment '创建者id',
    `creator`        varchar(64)  not null comment '创建者',
    `create_time`    datetime(3)         not null default current_timestamp(3),
    `modifier_id`    bigint null comment '更新者id',
    `modifier`       varchar(64) null comment '更新者',
    `modify_time`    datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `captcha_rule_code` (`code`, `tenant_id`)
) COMMENT ='验证码规则配置';

-- 验证码记录表
CREATE TABLE `captcha`
(
    `id`          bigint unsigned primary key auto_increment,
    `rule_code`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '规则编码（冗余，便于追溯；对应 captcha_rule.code）',
    `recipient`   VARCHAR(128) NOT NULL DEFAULT '' COMMENT '接收方：邮箱或手机号',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '验证码状态：PENDING 未使用 / USED 已使用 / EXPIRED 已过期',
    `code`        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '验证码',
    `expire_time` datetime(3)  NOT NULL DEFAULT current_timestamp(3) COMMENT '过期时间',

    `tenant_id`   bigint not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null     comment '额外信息, 使用json便于查询',
    `creator_id`  bigint       not null comment '创建者id',
    `creator`     varchar(64)  not null comment '创建者',
    `create_time` datetime(3)         not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3)         not null default current_timestamp(3) on update current_timestamp(3),
    KEY           `idx_captcha_rule_recipient` (`rule_code`, `recipient`)
) COMMENT ='验证码记录';
