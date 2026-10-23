CREATE TABLE `order`
(
    `id`              bigint unsigned primary key auto_increment,
    `order_no`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '订单号（业务唯一）',
    `member_id`       bigint unsigned NOT NULL DEFAULT 0 COMMENT '会员ID',
    `member_name`     VARCHAR(128) NOT NULL DEFAULT '' COMMENT '会员名称（冗余存储）',
    `total_amount`    DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '订单总金额',
    `pay_amount`      DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '实付金额',
    `order_status`    VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '订单状态：PENDING / PAID / SHIPPED / COMPLETED / CANCELLED',
    `receiver_name`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '收货人',
    `receiver_phone`  VARCHAR(128) NOT NULL DEFAULT '' COMMENT '收货电话（加密存储）',
    `receiver_address` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '收货地址',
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
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_order_member_id` (`member_id`),
    KEY `idx_order_status` (`order_status`)
) COMMENT ='订单';

CREATE TABLE `order_item`
(
    `id`          bigint unsigned primary key auto_increment,
    `order_id`    bigint unsigned NOT NULL DEFAULT 0 COMMENT '所属订单ID（外键）',
    `product_id`  bigint unsigned NOT NULL DEFAULT 0 COMMENT '商品ID',
    `product_name` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '商品名称（下单时快照）',
    `sku_code`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT 'SKU 编码（下单时快照）',
    `price`       DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '单价',
    `quantity`    INT          NOT NULL DEFAULT 0 COMMENT '购买数量',
    `amount`      DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '小计金额',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_order_item_order_id` (`order_id`),
    KEY `idx_order_item_product_id` (`product_id`)
) COMMENT ='订单项';
