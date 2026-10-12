CREATE TABLE `config`
(
    `id`          bigint unsigned primary key auto_increment,
    `servername`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '服务名（全局唯一，业务侧按 servername 拉取本服务系统参数）',
    `type`        VARCHAR(16)  NOT NULL DEFAULT 'LIST' COMMENT '结构类型：TREE 树形 / LIST 列表',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    `watermark`   bigint unsigned NOT NULL DEFAULT 0 COMMENT '水位：配置项每次变更 +1，调用方可据此刷新本地缓存',
    `remark`      VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_config_servername` (`servername`)
) COMMENT ='服务配置';

CREATE TABLE `config_value`
(
    `id`         bigint unsigned primary key auto_increment,
    `parent_id`  bigint unsigned not null default 0 comment '父级配置项 id（config_value.id）；顶级为 0',
    `config_id`  bigint unsigned not null default 0 comment '所属配置 id（config.id）',
    `code`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '配置项编码（同一配置下唯一，业务侧按 code 匹配）',
    `value`      TEXT NULL COMMENT '配置内容（文本或 JSON 字符串，解析方式由 value_type 决定）',
    `value_type` VARCHAR(16)  NOT NULL DEFAULT 'TEXT' COMMENT '配置内容类型：TEXT / JSON_OBJECT / JSON_ARRAY',
    `priority`   INT          NOT NULL DEFAULT 100 COMMENT '优先级（数值越小越靠前）',
    `status`     VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    `remark`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_config_value_config_id` (`config_id`),
    KEY `idx_config_value_parent_id` (`parent_id`),
    UNIQUE KEY `uk_config_value_code` (`config_id`, `code`)
) COMMENT ='配置项';
