-- 仓库主数据：库存按仓库维度记录（wms_inventory.warehouse_id 关联本表），code 唯一且创建后不可变；
-- type 区分仓库类型（SELF 自有 / THIRD_PARTY 第三方 / STORE 门店仓）。
CREATE TABLE `wms_warehouse`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            varchar(64)   not null default '' comment '仓库编码（唯一）',
    `name`            varchar(128)  not null default '' comment '仓库名称',
    `type`            varchar(16)   not null default 'SELF' comment '仓库类型：SELF 自有 / THIRD_PARTY 第三方 / STORE 门店仓',
    `province`        varchar(64)   not null default '' comment '省份',
    `city`            varchar(64)   not null default '' comment '城市',
    `district`        varchar(64)   not null default '' comment '区/县',
    `address`         varchar(512)  not null default '' comment '详细地址',
    `contact_name`    varchar(64)   not null default '' comment '联系人',
    `contact_phone`   varchar(32)   not null default '' comment '联系电话',
    `status`          varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`          bigint        null comment '所属组织ID',
    `org_name`        varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_warehouse_code` (`code`),
    KEY `idx_wms_warehouse_type` (`type`),
    KEY `idx_wms_warehouse_status` (`status`)
) COMMENT ='仓库主数据（库存按仓库维度记录）';

-- 商品库存台账：按 (仓库, SKU) 维度记录库存，同一 (warehouse_id, sku_id) 唯一；
-- available_qty 可用 / locked_qty 锁定 / total_qty 总量（=可用+锁定）便于即时查询；
-- sku/warehouse 名称冗余便于列表展示；safety_stock 安全库存用于缺货预警。
-- 库存数量变更走出入库流水（wms_stock_record），本表仅维护台账与基础字段。
CREATE TABLE `wms_inventory`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            varchar(64)     not null default '' comment '库存编码（唯一）',
    `sku_id`          bigint unsigned not null comment '商品SKU ID',
    `sku_code`        varchar(64)     not null default '' comment 'SKU编码（冗余）',
    `sku_name`        varchar(255)    not null default '' comment 'SKU名称（冗余）',
    `warehouse_id`    bigint unsigned not null comment '仓库ID',
    `warehouse_name`  varchar(128)    not null default '' comment '仓库名称（冗余）',
    `available_qty`   decimal(18, 3)  not null default 0.000 comment '可用数量',
    `locked_qty`      decimal(18, 3)  not null default 0.000 comment '锁定数量',
    `total_qty`       decimal(18, 3)  not null default 0.000 comment '总数量（可用+锁定）',
    `safety_stock`    decimal(18, 3)  not null default 0.000 comment '安全库存',
    `status`          varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`          bigint          null comment '所属组织ID',
    `org_name`        varchar(64)     null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_inventory_code` (`code`),
    UNIQUE KEY `uk_wms_inventory_wh_sku` (`warehouse_id`, `sku_id`),
    KEY `idx_wms_inventory_sku_id` (`sku_id`),
    KEY `idx_wms_inventory_warehouse_id` (`warehouse_id`),
    KEY `idx_wms_inventory_status` (`status`)
) COMMENT ='商品库存台账（按 仓库+SKU 维度记录可用/锁定/总数量）';

-- 出入库流水（append-only）：每次库存变动写一条，记录变动前后可用/锁定数量，便于追溯与对账；
-- 流水创建时驱动 wms_inventory 台账变化（见 StockRecordServiceImpl）。
-- biz_type 存枚举名（PURCHASE_IN 采购入库 / RETURN_IN 退货入库 / ORDER_RESERVE 下单占用 /
-- ORDER_RELEASE 取消释放 / ORDER_SHIP 发货出库 / ADJUST 盘点调整）；
-- direction 由 biz_type 对总量的影响推导：IN 实物入 / OUT 实物出 / NONE 状态变更（不影响总量）。
CREATE TABLE `wms_stock_record`
(
    `id`                bigint unsigned primary key auto_increment,
    `code`              varchar(64)     not null default '' comment '流水单号（唯一）',
    `warehouse_id`      bigint unsigned not null comment '仓库ID',
    `warehouse_name`    varchar(128)    not null default '' comment '仓库名称（冗余）',
    `sku_id`            bigint unsigned not null comment '商品SKU ID',
    `sku_code`          varchar(64)     not null default '' comment 'SKU编码（冗余）',
    `sku_name`          varchar(255)    not null default '' comment 'SKU名称（冗余）',
    `biz_type`          varchar(32)     not null default '' comment '业务类型（枚举名）',
    `direction`         varchar(8)      not null default '' comment '方向：IN 实物入 / OUT 实物出 / NONE 状态变更',
    `change_qty`        decimal(18, 3)  not null default 0.000 comment '变动数量（正数，方向见 direction）',
    `available_before`  decimal(18, 3)  not null default 0.000 comment '变动前可用数量',
    `available_after`   decimal(18, 3)  not null default 0.000 comment '变动后可用数量',
    `locked_before`     decimal(18, 3)  not null default 0.000 comment '变动前锁定数量',
    `locked_after`      decimal(18, 3)  not null default 0.000 comment '变动后锁定数量',
    `related_order_no`  varchar(64)     not null default '' comment '关联业务单号（如订单号）',
    `remark`            varchar(512)    not null default '' comment '备注',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_wms_stock_record_code` (`code`),
    KEY `idx_wms_stock_record_wh_sku` (`warehouse_id`, `sku_id`),
    KEY `idx_wms_stock_record_biz_type` (`biz_type`),
    KEY `idx_wms_stock_record_related_order_no` (`related_order_no`)
) COMMENT ='出入库流水（记录每一次库存变动，驱动 wms_inventory 台账变化）';
