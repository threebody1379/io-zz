CREATE TABLE `category`
(
    `id`          bigint unsigned primary key auto_increment,
    `name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '分类名称',
    `parent_id`   bigint unsigned NOT NULL DEFAULT 0 COMMENT '父级ID（0 表示顶级分类）',
    `id_path`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '祖先链（含自身），分号包裹格式：;1;2;',
    `sort`        INT          NOT NULL DEFAULT 0 COMMENT '排序（数值越小越靠前）',
    `icon`        VARCHAR(255) NOT NULL DEFAULT '' COMMENT '分类图标',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',
    `org_id`      bigint        null comment '所属组织ID',
    `org_name`    varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_category_parent_id` (`parent_id`),
    KEY `idx_category_name` (`name`),
    KEY `idx_category_status` (`status`)
) COMMENT ='商品分类';
