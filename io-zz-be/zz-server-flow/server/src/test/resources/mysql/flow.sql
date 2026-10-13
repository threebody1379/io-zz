-- 流程引擎（flow）建表脚本：表单定义 / 审批流程定义相关

-- 流程表单定义（表单头）
create table `flow_form`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '表单编码（租户内唯一）',
    `name`        varchar(128)  not null default '' comment '表单名称',
    `description` varchar(512)  not null default '' comment '表单说明',
    `version`     int           not null default 1 comment '版本号',
    `status`      varchar(16)   not null default 'DRAFT' comment '状态：DRAFT / ENABLED / DISABLED',

    `tenant_id`   bigint        not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_form_code` (`code`, `tenant_id`)
) comment = '流程表单定义';

-- 流程表单字段（与 flow_form 一对多）
create table `flow_form_field`
(
    `id`           bigint unsigned primary key auto_increment,
    `form_id`      bigint unsigned not null default 0 comment '所属表单ID',
    `code`         varchar(64)   not null default '' comment '字段编码（表单内唯一）',
    `name`         varchar(128)  not null default '' comment '字段名称/标签',
    `type`         varchar(32)   not null default '' comment '字段类型：TEXT / TEXTAREA / NUMBER / AMOUNT / PASSWORD / DATE / DATETIME / SINGLE_SELECTOR / MULTI_SELECTOR / USER_SELECTOR / ORG_SELECTOR / DIVIDER / ATTACHMENT',
    `sort`         int           not null default 0 comment '显示排序（升序）',
    `default_value` varchar(512) null comment '默认值',
    `placeholder`  varchar(256)  null comment '占位提示',
    `style`        json          null comment '样式/布局配置',
    `options`      json          null comment '选项（单选/多选等选择器类字段使用）',

    `tenant_id`    bigint        not null default 0 comment '租户',

    `feature`      bigint unsigned not null default 0 comment '特性标识。bit 位：REQUIRED(1)/READONLY(2)/HIDDEN(4)',
    `ext`          json          null comment '额外信息, 使用json便于查询',
    `creator_id`   bigint        not null comment '创建者id',
    `creator`      varchar(64)   not null comment '创建者',
    `create_time`  datetime(3)   not null default current_timestamp(3),
    `modifier_id`  bigint        null comment '更新者id',
    `modifier`     varchar(64)   null comment '更新者',
    `modify_time`  datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_form_field_code` (`form_id`, `code`),
    KEY           `idx_flow_form_field_form_id` (`form_id`)
) comment = '流程表单字段';

-- 审批流程定义（模板）
create table `flow_template`
(
    `id`             bigint unsigned primary key auto_increment,
    `category_id`    bigint unsigned not null default 0 comment '流程分类ID',
    `code`           varchar(64)   not null default '' comment '流程编码（租户内唯一）',
    `name`           varchar(128)  not null default '' comment '流程名称',
    `description`    varchar(512)  not null default '' comment '流程说明',
    `icon`           varchar(256)  not null default '' comment '图标',
    `form_id`        bigint unsigned null comment '关联表单ID',
    `flowable_def_id` varchar(128) null comment 'Flowable 流程定义ID（部署后返回）',
    `version`        int           not null default 1 comment '版本号',
    `priority`       int           not null default 0 comment '显示顺序（升序）',
    `status`         varchar(16)   not null default 'DRAFT' comment '状态：DRAFT / ENABLED / DISABLED',
    `start_scope`    varchar(32)   null comment '可发起的数据范围：ALL / ORG / ORG_AND_CHILD / CUSTOM_ORG / CUSTOM_USER / SELF',
    `data_scope_ids` json          null comment '自定义范围ID列表（CUSTOM_ORG 时为组织ID，CUSTOM_USER 时为用户ID）',
    `owner_id`       bigint        null comment '流程管理员ID',
    `owner_name`     varchar(64)   null comment '流程管理员姓名',

    `tenant_id`      bigint        not null default 0 comment '租户',

    `feature`        bigint unsigned not null default 0 comment '特性标识。bit 位：SYSTEM_ONLY(1)',
    `ext`            json          null comment '额外信息, 使用json便于查询',
    `creator_id`     bigint        not null comment '创建者id',
    `creator`        varchar(64)   not null comment '创建者',
    `create_time`    datetime(3)   not null default current_timestamp(3),
    `modifier_id`    bigint        null comment '更新者id',
    `modifier`       varchar(64)   null comment '更新者',
    `modify_time`    datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_template_code` (`code`, `tenant_id`),
    KEY             `idx_flow_template_category_id` (`category_id`),
    KEY             `idx_flow_template_form_id` (`form_id`)
) comment = '审批流程定义';

-- 流程分类（树形）
create table `flow_template_category`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '分类编码（租户内唯一）',
    `name`        varchar(128)  not null default '' comment '分类名称',
    `parent_id`   bigint unsigned null default null comment '上级分类，根节点为 null',
    `id_path`     varchar(512)  not null default '' comment 'id路径 分号: 分割',
    `priority`    int           not null default 0 comment '显示顺序',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint        not null default 0 comment '租户',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `flow_template_category_code` (`code`, `tenant_id`),
    KEY           `idx_flow_template_category_parent_id` (`parent_id`)
) comment = '流程分类';
