-- 短链相关表：与 ShortUrlRule.java / ShortUrl.java 一一对应。
-- 说明：主键自增；status 存 EnableEnum 名（ENABLE / DISABLE）；short_code 唯一用于重定向解析。

-- 短链规则表：定义某一 host 下的短链生成策略
CREATE TABLE `short_url_rule`
(
    `id`              BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    `code`            VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '规则编码（唯一，短链生成时按规则匹配）',
    `name`            VARCHAR(128) NOT NULL DEFAULT '' COMMENT '规则名称',
    `short_code_host` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '短链域名（对外访问的 host）',
    `original_host`   VARCHAR(255) NOT NULL DEFAULT '' COMMENT '原始域名（被缩短的长链 host）',
    `expire_sec`      BIGINT       NOT NULL DEFAULT 0 COMMENT '失效秒数（0 表示永久有效）',
    `max_access_limit` INT         NOT NULL DEFAULT 0 COMMENT '最大访问次数（0 表示不限）',
    `status`          VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',

    `tenant_id`   BIGINT        NOT NULL DEFAULT 0 COMMENT '租户',
    `org_id`      BIGINT(20)    NOT NULL DEFAULT 0 COMMENT '所属机构id',
    `org_name`    VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '所属机构名称',
    `feature`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '特性标识。bit 位标识不同的特性',
    `ext`         JSON          NULL COMMENT '额外信息, 使用json便于查询',
    `creator_id`  BIGINT        NOT NULL COMMENT '创建者id',
    `creator`     VARCHAR(64)   NOT NULL COMMENT '创建者',
    `create_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `modifier_id` BIGINT        NULL COMMENT '更新者id',
    `modifier`    VARCHAR(64)   NULL COMMENT '更新者',
    `modify_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),

    UNIQUE KEY `uk_short_url_rule_code_tenant` (`code`, `tenant_id`),
    KEY `idx_short_url_rule_status` (`status`)
) COMMENT ='短链规则';

-- 短链记录表：单次短链生成结果
CREATE TABLE `short_url`
(
    `id`           BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    `rule_code`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '规则编码（关联 short_url_rule.code）',
    `path`         VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '原始链接在 original_host 下的路径',
    `short_code`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '短链码（对外访问路径，唯一）',
    `access_count` BIGINT       NOT NULL DEFAULT 0 COMMENT '访问次数',
    `open_time`    DATETIME(3)  NULL COMMENT '生效时间',
    `close_time`   DATETIME(3)  NULL COMMENT '失效时间',

    `org_id`      BIGINT(20)    NOT NULL DEFAULT 0 COMMENT '所属机构id',
    `org_name`    VARCHAR(32)   NOT NULL DEFAULT '' COMMENT '所属机构名称',
    `feature`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '特性标识。bit 位标识不同的特性',
    `ext`         JSON          NULL COMMENT '额外信息, 使用json便于查询',
    `creator_id`  BIGINT        NOT NULL COMMENT '创建者id',
    `creator`     VARCHAR(64)   NOT NULL COMMENT '创建者',
    `create_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `modifier_id` BIGINT        NULL COMMENT '更新者id',
    `modifier`    VARCHAR(64)   NULL COMMENT '更新者',
    `modify_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),

    KEY `idx_short_url_rule_code` (`rule_code`),
    KEY `idx_short_url_short_code` (`short_code`),
    KEY `idx_short_url_open_close` (`open_time`, `close_time`)
) COMMENT ='短链记录';
