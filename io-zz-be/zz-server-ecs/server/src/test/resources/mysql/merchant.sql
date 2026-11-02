-- 商户中心：商户 / 门店档案（一商户对应一门店，code 即门店编码）
-- 门店编码同时用于线下支付渠道报文（pay_order.store_no → 微信 store_info.id / 支付宝 store_id），创建后不可变。
CREATE TABLE `merchant`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           varchar(64)   not null default '' comment '商户/门店编码（唯一，创建后不可变）',
    `name`           varchar(128)  not null default '' comment '商户/门店名称',
    `type`           varchar(16)   not null default 'SELF' comment '商户类型：SELF-自营 / JOIN-入驻 / OTHER-其它',
    `logo`           varchar(512)  not null default '' comment '门头图/Logo URL',
    `contact_name`   varchar(64)   not null default '' comment '联系人',
    `phone`          varchar(64)   not null default '' comment '联系电话',
    `business_hours` varchar(128)  not null default '' comment '营业时间（如 09:00-22:00，多时段用逗号分隔）',
    `province`       varchar(64)   not null default '' comment '省',
    `province_code`  varchar(64)   not null default '' comment '省编码（region.code）',
    `city`           varchar(64)   not null default '' comment '市',
    `city_code`      varchar(64)   not null default '' comment '市编码（region.code）',
    `district`       varchar(64)   not null default '' comment '区/县',
    `district_code`  varchar(64)   not null default '' comment '区/县编码（region.code）',
    `town`           varchar(64)   not null default '' comment '镇/乡/街道（选填）',
    `town_code`      varchar(64)   not null default '' comment '镇编码（region.code，选填）',
    `detail`         varchar(256)  not null default '' comment '详细地址（门牌号/街道）',
    `longitude`      decimal(10, 6) null comment '经度（WGS84）',
    `latitude`       decimal(10, 6) null comment '纬度（WGS84）',
    `poi_id`         varchar(64)   not null default '' comment '高德POI ID（地图选点选中具体地点时有值）',
    `poi_name`       varchar(255)  not null default '' comment 'POI名称（地图选点选中的地点名，用于展示与检索）',
    `description`    varchar(512)  not null default '' comment '商户说明',
    `priority`       int           not null default 0 comment '显示顺序（升序）',
    `status`         varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`         bigint        null comment '所属组织ID',
    `org_name`       varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（SELF_PICKUP-支持自提 / DELIVERY-支持配送）',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_merchant_code` (`code`),
    KEY `idx_merchant_name` (`name`),
    KEY `idx_merchant_status` (`status`),
    KEY `idx_merchant_type` (`type`)
) COMMENT ='商户/门店（一商户对应一门店，code 即门店编码）';

-- 商户附件：门店图片 / 证照等文件，直接归属商户（merchant_id）；门店主图仍在 merchant.logo
CREATE TABLE `merchant_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `merchant_id` bigint unsigned not null default 0 comment '归属商户/门店ID（merchant.id）',
    `name`        varchar(255)  not null default '' comment '附件名称（便于展示/检索）',
    `usage_type`  varchar(16)   not null default 'OTHER' comment '用途：LOGO-门头图 / ENVIRONMENT-门店环境 / LICENSE-营业执照 / PERMIT-经营许可证 / OTHER-其它',
    `file_type`   varchar(16)   not null default 'IMAGE' comment '文件类型：IMAGE-图片 / VIDEO-视频',
    `url`         varchar(512)  not null default '' comment '访问地址（OSS 等）',
    `priority`    int           not null default 0 comment '显示顺序（升序）',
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
    KEY `idx_merchant_attachment_merchant` (`merchant_id`, `priority`),
    KEY `idx_merchant_attachment_usage` (`usage_type`),
    KEY `idx_merchant_attachment_status` (`status`)
) COMMENT ='商户附件（门店图片/证照等，直接归属 merchant）';
