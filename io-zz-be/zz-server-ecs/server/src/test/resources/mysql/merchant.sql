-- 商户中心：商户主体 / 门店档案（一商户多门店）/ 商户与门店附件
-- 全新环境初始化用本脚本；存量环境按本文件末尾的 ALTER TABLE 迁移语句升级。
-- merchant.code = 商户编码；merchant_store.code = 门店编码（线下支付渠道门店号，创建后不可变）
-- merchant_attachment.ref_type 标识归属：MERCHANT-商户级附件（营业执照 / 许可证）/ STORE-门店级附件（门头图 / 环境图）；ref_id 为对应主体ID

-- 商户主体：结算 / 资质 / 组织归属，一个商户下可挂多个门店
CREATE TABLE `merchant`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           varchar(64)   not null default '' comment '商户编码（唯一，创建后不可变）',
    `name`           varchar(128)  not null default '' comment '商户名称',
    `type`           varchar(16)   not null default 'SELF' comment '商户类型：SELF-自营 / JOIN-入驻 / OTHER-其它',
    `contact_name`   varchar(64)   not null default '' comment '商户联系人',
    `phone`          varchar(64)   not null default '' comment '商户联系电话',
    `description`    varchar(512)  not null default '' comment '商户说明',
    `priority`       int           not null default 0 comment '显示顺序（升序）',
    `status`         varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`         bigint        null comment '所属组织ID',
    `org_name`       varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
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
) COMMENT ='商户主体（一商户多门店，经营属性见 merchant_store）';

-- 门店档案：隶属于 merchant 的实际经营地点，一商户可有多门店
CREATE TABLE `merchant_store`
(
    `id`              bigint unsigned primary key auto_increment,
    `merchant_id`     bigint unsigned not null default 0 comment '归属商户ID（merchant.id，创建后不可变）',
    `code`            varchar(64)   not null default '' comment '门店编码（唯一，创建后不可变；线下渠道门店号按 store_id 回查此值 → 微信 store_info.id / 支付宝 store_id）',
    `name`            varchar(128)  not null default '' comment '门店名称',
    `logo`            varchar(512)  not null default '' comment '门头图/Logo URL',
    `contact_name`    varchar(64)   not null default '' comment '门店联系人',
    `phone`           varchar(64)   not null default '' comment '门店联系电话',
    `business_hours`  varchar(128)  not null default '' comment '营业时间（如 09:00-22:00，多时段用逗号分隔）',
    `province`        varchar(64)   not null default '' comment '省',
    `province_code`   varchar(64)   not null default '' comment '省编码（region.code）',
    `city`            varchar(64)   not null default '' comment '市',
    `city_code`       varchar(64)   not null default '' comment '市编码（region.code）',
    `district`        varchar(64)   not null default '' comment '区/县',
    `district_code`   varchar(64)   not null default '' comment '区/县编码（region.code）',
    `town`            varchar(64)   not null default '' comment '镇/乡/街道（选填）',
    `town_code`       varchar(64)   not null default '' comment '镇编码（region.code，选填）',
    `detail`          varchar(256)  not null default '' comment '详细地址（门牌号/街道）',
    `longitude`       decimal(10, 6) null comment '经度（WGS84）',
    `latitude`        decimal(10, 6) null comment '纬度（WGS84）',
    `poi_id`          varchar(64)   not null default '' comment '高德POI ID',
    `poi_name`        varchar(255)  not null default '' comment 'POI名称',
    `description`     varchar(512)  not null default '' comment '门店说明',
    `priority`        int           not null default 0 comment '显示顺序（升序）',
    `status`          varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`          bigint        null comment '所属组织ID（冗余自商户）',
    `org_name`        varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（SELF_PICKUP-支持自提 / DELIVERY-支持配送）',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_merchant_store_code` (`code`),
    KEY `idx_merchant_store_merchant` (`merchant_id`, `priority`, `id`),
    KEY `idx_merchant_store_name` (`name`),
    KEY `idx_merchant_store_status` (`status`),
    KEY `idx_merchant_store_org` (`org_id`)
) COMMENT ='门店档案（一商户多门店，code 为线下支付门店号）';

-- 商户 / 门店附件：ref_type 标识归属（MERCHANT / STORE），ref_id 为对应主体ID
CREATE TABLE `merchant_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `ref_type`    varchar(16)   not null default 'MERCHANT' comment '归属对象类型：MERCHANT-商户 / STORE-门店',
    `ref_id`      bigint unsigned not null default 0 comment '归属对象ID（merchant.id / merchant_store.id）',
    `name`        varchar(255)  not null default '' comment '附件名称（便于展示/检索）',
    `usage_type`  varchar(16)   not null default 'OTHER' comment '用途：LOGO-门头图 / ENVIRONMENT-门店环境 / LICENSE-营业执照 / PERMIT-经营许可证 / OTHER-其它',
    `file_type`   varchar(16)   not null default 'IMAGE' comment '文件类型：IMAGE-图片 / VIDEO-视频',
    `url`         varchar(512)  not null default '' comment '访问地址（OSS 等）',
    `priority`    int           not null default 0 comment '显示顺序（升序）',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_merchant_attachment_ref` (`ref_type`, `ref_id`, `priority`),
    KEY `idx_merchant_attachment_usage` (`usage_type`),
    KEY `idx_merchant_attachment_status` (`status`)
) COMMENT ='商户 / 门店附件（证照归商户 MERCHANT，门头图与环境图归门店 STORE）';

-- 存量库升级（全新环境无需执行）：merchant_id + store_id → ref_type + ref_id，先回填数据再删旧列
-- alter table `merchant_attachment`
--     add column `ref_type` varchar(16) not null default 'MERCHANT' comment '归属对象类型：MERCHANT-商户 / STORE-门店' after `id`,
--     add column `ref_id` bigint unsigned not null default 0 comment '归属对象ID（merchant.id / merchant_store.id）' after `ref_type`,
--     add key `idx_merchant_attachment_ref` (`ref_type`, `ref_id`, `priority`);
-- update `merchant_attachment`
--     set `ref_type` = if(`store_id` = 0, 'MERCHANT', 'STORE'),
--         `ref_id` = if(`store_id` = 0, `merchant_id`, `store_id`);
-- alter table `merchant_attachment`
--     drop key `idx_merchant_attachment_owner`,
--     drop column `merchant_id`,
--     drop column `store_id`;
