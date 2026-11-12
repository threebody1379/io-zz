-- 发号器相关表：与 SeqnoScene.java / SeqnoLog.java 一一对应。
-- 说明：主键自增；status 存 EnableEnum 名（ENABLE / DISABLE）；reset_type 存 SeqnoScene.ResetType 名。
-- 两张表均为全局共享数据（无 tenant_id）：场景是全局配置，流水为 append-only 日志，可见性由场景 code 间接决定。

-- 发号器场景定义表：定义每个业务场景的编码生成规则
CREATE TABLE `seqno_scene`
(
    `id`             BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    `code`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '场景编码（全局唯一，其它服务按此取号）',
    `name`           VARCHAR(128) NOT NULL DEFAULT '' COMMENT '场景名称',
    `owner`          JSON         NULL COMMENT '归属服务名数组（后端服务名，如 ["order-service","pay-service"]）',
    `prefix`         VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '编码前缀',
    `pattern`        VARCHAR(256) NULL COMMENT '编码模板（${date}/${seq}/${param}/${code}/${prefix}/${check}/${random}）；为空走兼容模式',
    `date_pattern`   VARCHAR(32)  NULL COMMENT '兼容模式日期格式（Java DateTimeFormatter 模式，如 yyyyMMdd）；为空则不拼接日期',
    `seq_length`     INT          NOT NULL DEFAULT 5 COMMENT '流水号位数（不足左侧补零）',
    `seq_start`      BIGINT       NOT NULL DEFAULT 1 COMMENT '流水起始值',
    `step`           INT          NOT NULL DEFAULT 1 COMMENT '步长（每次递增）',
    `reset_type`     VARCHAR(16)  NOT NULL DEFAULT 'NONE' COMMENT '重置周期：NONE / DAILY / MONTHLY / YEARLY',
    `current_value`  BIGINT       NOT NULL DEFAULT 1 COMMENT '当前流水值（下一次发号取值）',
    `last_issue_date` VARCHAR(16) NULL COMMENT '最近一次发号的周期键（yyyy/yyyyMM/yyyyMMdd/...），用于重置判定',
    `status`         VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    `remark`         VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',

    `feature`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '特性标识。bit 位标识不同的特性',
    `ext`         JSON          NULL COMMENT '额外信息, 使用json便于查询',
    `creator_id`  BIGINT        NOT NULL COMMENT '创建者id',
    `creator`     VARCHAR(64)   NOT NULL COMMENT '创建者',
    `create_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `modifier_id` BIGINT        NULL COMMENT '更新者id',
    `modifier`    VARCHAR(64)   NULL COMMENT '更新者',
    `modify_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),

    UNIQUE KEY `uk_seqno_scene_code` (`code`)
) COMMENT ='发号器场景定义';

-- 发号器流水表：每次成功发号追加一条记录（append-only）
CREATE TABLE `seqno_log`
(
    `id`             BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    `scene_id`       BIGINT       NOT NULL DEFAULT 0 COMMENT '场景ID（关联 seqno_scene.id）',
    `biz_date`       VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '发号时的周期键（yyyy/yyyyMM/yyyyMMdd/...，无周期时为 yyyyMMdd）',
    `seq_value`      BIGINT       NOT NULL DEFAULT 0 COMMENT '本次流水值',
    `generated_code` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '生成的完整编码',

    `feature`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '特性标识。bit 位标识不同的特性',
    `ext`         JSON          NULL COMMENT '额外信息, 使用json便于查询',
    `creator_id`  BIGINT        NOT NULL COMMENT '创建者id',
    `creator`     VARCHAR(64)   NOT NULL COMMENT '创建者',
    `create_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),

    KEY `idx_seqno_log_scene_id` (`scene_id`),
    KEY `idx_seqno_log_generated_code` (`generated_code`)
) COMMENT ='发号器流水';
