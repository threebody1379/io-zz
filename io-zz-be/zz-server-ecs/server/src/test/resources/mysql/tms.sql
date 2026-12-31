-- 运输管理（tms）：物流供应商档案 / 物流单
-- 全新环境初始化用本脚本；存量环境按文件末尾的迁移说明升级。
-- 物流单只存 supplier_id（tms_supplier.id），不冗余供应商档案字段；单号由后端生成且创建后不可变。
-- 订单侧只通过 order_id / order_no 关联，不反向改写订单；收货电话加密存储。
-- tms_supplier.ext 存承运商接入凭据；SF 示例：
-- {"partnerId":"...","checkWord":"...","monthlyCard":"...","endpoint":"https://sfapi-sbox.sf-express.com/std/service","expressTypeId":1,"payMethod":1,"phoneLast4":"0001"}
-- MOCK（本地模拟承运商，仅 tms.mock-provider.enabled=true 时可用）示例：
-- {"trackingNoPrefix":"MOCK","stepSeconds":300,"terminalStatus":"SIGNED"}，也可直接传 {} 用默认值。
-- 该配置写在已有 JSON 列，不涉及列变更，无需 ALTER TABLE。

-- 物流供应商（承运商）档案
CREATE TABLE `tms_supplier`
(
    `id`            bigint unsigned primary key auto_increment,
    `type`          varchar(24)   not null default 'SF' comment '承运商类型：SF-顺丰 / MOCK-本地模拟',
    `description`   varchar(512)  not null default '' comment '供应商说明（展示与检索用）',
    `priority`      int           not null default 0 comment '显示顺序（升序）',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`        bigint        null comment '所属组织ID',
    `org_name`      varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_tms_supplier_type` (`type`),
    KEY `idx_tms_supplier_status` (`status`)
) COMMENT ='物流供应商（承运商）档案';

-- 物流单：一次发货的单据，单号 EO + 雪花ID
CREATE TABLE `tms_express_order`
(
    `id`              bigint unsigned primary key auto_increment,
    `express_order_no` varchar(64)   not null default '' comment '物流单号（唯一，后端生成，创建后不可变）',
    `supplier_id`     bigint unsigned not null default 0 comment '物流供应商ID（tms_supplier.id）',
    `tracking_no`     varchar(64)   not null default '' comment '承运商运单号（待发货时可为空）',
    `order_id`        bigint unsigned not null default 0 comment '关联订单ID（order.id）',
    `order_no`        varchar(64)   not null default '' comment '关联订单号（冗余，便于按单号查物流单）',
    `status`          varchar(24)   not null default 'PENDING' comment '物流状态：PENDING-待发货 / IN_TRANSIT-运输中 / DELIVERED-已送达 / SIGNED-已签收 / EXCEPTION-异常 / CANCELLED-已取消',
    `sender_name`     varchar(64)   not null default '' comment '发货人',
    `sender_phone`    varchar(64)   not null default '' comment '发货电话',
    `sender_address`  varchar(256)  not null default '' comment '发货地址',
    `receiver_name`   varchar(64)   not null default '' comment '收货人',
    `receiver_phone`  varchar(128)  not null default '' comment '收货电话（加密存储）',
    `receiver_address` varchar(256) not null default '' comment '收货地址',
    `quantity`        int           not null default 0 comment '包裹件数',
    `weight`          decimal(12, 3) not null default 0.000 comment '计费重量（kg）',
    `freight_amount`  decimal(14, 2) not null default 0.00 comment '运费',
    `ship_time`       datetime(3)   null comment '发货时间',
    `delivery_time`   datetime(3)   null comment '送达 / 签收时间',
    `remark`          varchar(512)  not null default '' comment '备注',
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
    UNIQUE KEY `uk_tms_express_order_no` (`express_order_no`),
    KEY `idx_tms_express_order_tracking_no` (`tracking_no`),
    KEY `idx_tms_express_order_supplier` (`supplier_id`, `id`),
    KEY `idx_tms_express_order_order` (`order_id`),
    KEY `idx_tms_express_order_order_no` (`order_no`),
    KEY `idx_tms_express_order_status` (`status`, `id`),
    KEY `idx_tms_express_order_ship_time` (`ship_time`)
) COMMENT ='物流单';

-- 存量库升级（全新环境无需执行）：
-- 1) 全新环境直接执行上面两条 CREATE TABLE（重复执行时改为 CREATE TABLE IF NOT EXISTS）。
-- 2) 已有 tms_supplier 但没有 type 列时，补列与索引（列位置不影响功能）：
-- alter table `tms_supplier`
--     add column `type` varchar(24) not null default 'SF' comment '承运商类型：SF-顺丰 / MOCK-本地模拟' after `id`,
--     add key `idx_tms_supplier_type` (`type`);
-- 3) 类型枚举收敛为 SF / MOCK：已有 type 列且存了旧值（ZTO / YTO / ... / OTHER）时，
--    旧值无法反序列化，必须先回填再改默认值：
-- update `tms_supplier` set `type` = 'SF' where `type` <> 'SF' or `type` is null;
-- alter table `tms_supplier`
--     modify column `type` varchar(24) not null default 'SF' comment '承运商类型：SF-顺丰 / MOCK-本地模拟';
-- 注：新增 MOCK 模拟承运商复用已有 type / ext 列，不新增字段，无需 DDL；
--     仅由 tms.mock-provider.enabled=true 控制适配器是否装配。
-- 4) 供应商档案已去掉名称 / 简称 / 联系人 / 联系电话 / 官网列：先删索引再删列，
--    这些列的数据不再被实体使用，删除前如需留档请自行备份：
-- alter table `tms_supplier`
--     drop key `idx_tms_supplier_name`,
--     drop column `name`,
--     drop column `short_name`,
--     drop column `contact_name`,
--     drop column `contact_phone`,
--     drop column `website`;
-- 5) 实体 Shipment 更名为 ExpressOrder，表名 / 单号列同步更名（存量库执行）：
-- rename table `tms_shipment` to `tms_express_order`;
-- alter table `tms_express_order`
--     change column `shipment_no` `express_order_no` varchar(64) not null default ''
--         comment '物流单号（唯一，后端生成，创建后不可变）';
-- 原有索引名 idx_tms_shipment_* / uk_tms_shipment_no 会自动跟随列改名，功能不受影响；
-- 如需与建表脚本命名一致，可自行 DROP KEY + ADD KEY 逐个重建。
-- 6) 供应商档案去掉 code 列：该字段无业务消费方，展示 / 检索统一用 type + description。
--    先删唯一索引再删列；删除前如需留档请自行备份：
-- alter table `tms_supplier` drop key `uk_tms_supplier_code`;
-- alter table `tms_supplier` drop column `code`;
