CREATE TABLE `product`
(
    `id`          bigint unsigned primary key auto_increment,
    `name`        VARCHAR(255) NOT NULL DEFAULT '' COMMENT '商品名称',
    `product_category_id` bigint unsigned NOT NULL DEFAULT 0 COMMENT '所属商品分类ID',
    `code`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '货号（商家自定义编码）',
    `price`       DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '售价',
    `cover`       VARCHAR(512) NOT NULL DEFAULT '' COMMENT '封面图 URL',
    `description` TEXT          NULL COMMENT '商品描述',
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
    KEY `idx_product_product_category_id` (`product_category_id`),
    KEY `idx_product_name` (`name`),
    KEY `idx_product_code` (`code`),
    KEY `idx_product_status` (`status`)
) COMMENT ='商品（SPU）';

CREATE TABLE `product_sku`
(
    `id`               bigint unsigned primary key auto_increment,
    `sku_code`         VARCHAR(64)  NOT NULL DEFAULT '' COMMENT 'SKU 编码',
    `sku_name`         VARCHAR(255) NOT NULL DEFAULT '' COMMENT 'SKU 名称',
    `type`             VARCHAR(16)  NOT NULL DEFAULT 'PHYSICAL' COMMENT '类型：PHYSICAL-实物 / VIRTUAL-虚拟',
    `price`            DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT 'SKU 价格',
    `status`           VARCHAR(16)  NOT NULL DEFAULT 'ENABLE' COMMENT '状态：ENABLE / DISABLE',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_product_sku_code` (`sku_code`),
    KEY `idx_product_sku_status` (`status`)
) COMMENT ='商品 SKU（独立维护，库存由 WMS 负责）';
