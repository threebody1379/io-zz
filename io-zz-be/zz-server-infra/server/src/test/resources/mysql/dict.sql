CREATE TABLE `dict`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '字典编码（全局唯一，业务侧按 code 取字典）',
    `name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '字典名称',
    `type`        VARCHAR(16)  NOT NULL DEFAULT 'LIST' COMMENT '结构类型：TREE 树形 / LIST 列表',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    `watermark`   bigint unsigned NOT NULL DEFAULT 0 COMMENT '水位：字典取值每次变更 +1，调用方可据此刷新本地缓存',
    `remark`      VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',

    `tenant_id`   bigint not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_dict_code` (`code`, `tenant_id`)
) COMMENT ='数据字典';

CREATE TABLE `dict_value`
(
    `id`         bigint unsigned primary key auto_increment,
    `parent_id`  bigint unsigned not null default 0 comment '父级取值 id（dict_value.id）；顶级为 0',
    `dict_id`    bigint unsigned not null default 0 comment '所属字典 id（dict.id）',
    `code`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '取值编码（同一字典下唯一，业务侧按 code 匹配）',
    `value`      TEXT NULL COMMENT '取值内容（文本或 JSON 字符串，解析方式由 value_type 决定）',
    `value_type` VARCHAR(16)  NOT NULL DEFAULT 'TEXT' COMMENT '取值内容类型：TEXT / JSON_OBJECT / JSON_ARRAY',
    `priority`   INT          NOT NULL DEFAULT 100 COMMENT '优先级（数值越小越靠前，下拉选项按此排序）',
    `status`     VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '启用状态：ENABLE / DISABLE',
    `remark`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '备注',

    `tenant_id`   bigint not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint not null comment '创建者id',
    `creator`     varchar(64) not null comment '创建者',
    `create_time` datetime(3) not null default current_timestamp(3),
    `modifier_id` bigint null comment '更新者id',
    `modifier`    varchar(64) null comment '更新者',
    `modify_time` datetime(3) not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_dict_value_dict_id` (`dict_id`),
    KEY `idx_dict_value_parent_id` (`parent_id`),
    UNIQUE KEY `uk_dict_value_code` (`dict_id`, `code`, `tenant_id`)
) COMMENT ='字典取值';
