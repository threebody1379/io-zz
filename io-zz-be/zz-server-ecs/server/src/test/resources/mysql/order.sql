-- 订单中心：订单主表 / 订单明细 / 订单支付 / 订单优惠明细
-- 全新环境初始化用本脚本；存量环境按交付说明中的 ALTER TABLE 迁移语句升级。
-- 金额口径：
--   order.total_amount = order.item_amount + order.freight_amount
--   order.pay_amount   = order.total_amount - order.discount_amount
--   order.paid_amount 由 order_payment 汇总回写；order.refund_amount 由退款累计回写
-- 表名 order 为 MySQL 保留字，SQL 中一律加反引号（实体 @TableName 同样带反引号）。

-- 订单主表：自有商城订单（外部平台暂不接入，source_platform 当前恒为 SELF）
CREATE TABLE `order`
(
    `id`              bigint unsigned primary key auto_increment,
    `order_no`        varchar(64)   not null default '' comment '订单号（唯一，后端生成，创建后不可变）',
    `order_type`      varchar(24)   not null default '' comment '订单类型：PHYSICAL/VIRTUAL/HOTEL/TICKET/FLIGHT/FOOD/OTHER',
    `source_platform` varchar(24)   not null default 'SELF' comment '订单来源平台：SELF-自有商城（外部平台暂不接入）',
    `merchant_id`     bigint unsigned not null default 0 comment '商户ID（merchant.id）',
    `merchant_code`   varchar(64)   not null default '' comment '商户编码（冗余 merchant.code，即门店编码，对齐 pay_order.store_no）',
    `merchant_name`   varchar(128)  not null default '' comment '商户名称（冗余 merchant.name）',
    `trade_scene`     varchar(16)   not null default 'ONLINE' comment '交易场景：ONLINE-线上 / OFFLINE-线下门店',
    `member_id`       bigint unsigned not null default 0 comment '会员ID',
    `member_name`     varchar(128)  not null default '' comment '会员名称（冗余 member.nickname）',
    `status`          varchar(24)   not null default 'PENDING' comment '订单状态：PENDING-待支付 / PARTIAL_PAID-部分支付（预售定金已付待补尾款）/ PAID / FULFILLING / SHIPPED / COMPLETED / CANCELLED / CLOSED / REFUNDING / REFUNDED',
    `pay_status`      varchar(24)   not null default 'UNPAID' comment '支付状态：UNPAID/PARTIAL/PAID/PARTIAL_REFUNDED/REFUNDED',
    `currency`        varchar(8)    not null default 'CNY' comment '币种：CNY',
    `item_amount`     decimal(14, 2) not null default 0.00 comment '商品金额（各行小计之和）',
    `freight_amount`  decimal(14, 2) not null default 0.00 comment '运费',
    `discount_amount` decimal(14, 2) not null default 0.00 comment '优惠金额（订单优惠明细之和）',
    `total_amount`    decimal(14, 2) not null default 0.00 comment '订单总金额 = 商品金额 + 运费',
    `pay_amount`      decimal(14, 2) not null default 0.00 comment '应付金额 = 订单总金额 - 优惠金额',
    `paid_amount`     decimal(14, 2) not null default 0.00 comment '实收金额（支付记录汇总回写）',
    `refund_amount`   decimal(14, 2) not null default 0.00 comment '已退金额（退款累计回写）',
    `receiver_name`     varchar(64)   not null default '' comment '收货人',
    `receiver_phone`    varchar(128)  not null default '' comment '收货电话（加密存储）',
    `receiver_province` varchar(64)   not null default '' comment '省',
    `receiver_province_code` varchar(64) not null default '' comment '省编码（region.code）',
    `receiver_city`     varchar(64)   not null default '' comment '市',
    `receiver_city_code` varchar(64)  not null default '' comment '市编码（region.code）',
    `receiver_district` varchar(64)   not null default '' comment '区/县',
    `receiver_district_code` varchar(64) not null default '' comment '区/县编码（region.code）',
    `receiver_town`     varchar(64)   not null default '' comment '镇/乡/街道（选填）',
    `receiver_town_code` varchar(64)  not null default '' comment '镇编码（region.code，选填）',
    `receiver_detail`   varchar(256)  not null default '' comment '详细地址（门牌号/街道）',
    `buyer_remark`     varchar(512)  not null default '' comment '买家留言',
    `seller_remark`    varchar(512)  not null default '' comment '卖家备注',
    `remark`           varchar(512)  not null default '' comment '备注',
    `cancel_reason`    varchar(512)  not null default '' comment '取消原因',
    `order_time`      datetime(3)   null comment '下单时间',
    `pay_time`        datetime(3)   null comment '支付时间',
    `delivery_time`   datetime(3)   null comment '发货/履约开始时间',
    `finish_time`     datetime(3)   null comment '完成时间',
    `cancel_time`     datetime(3)   null comment '取消时间',
    `close_time`      datetime(3)   null comment '关闭时间',
    `org_id`          bigint        null comment '所属组织ID',
    `org_name`        varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（ABNORMAL-异常单 / RECONCILED-已对账）',
    `ext`         json          null comment '额外信息, 使用json便于查询（出行人、入住信息等平台差异字段）',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_order_member_id` (`member_id`, `id`),
    KEY `idx_order_status` (`status`, `id`),
    KEY `idx_order_pay_status` (`pay_status`, `id`),
    KEY `idx_order_merchant` (`merchant_id`),
    KEY `idx_order_merchant_code` (`merchant_code`),
    KEY `idx_order_create_time` (`create_time`)
) COMMENT ='订单主表';

-- 订单明细：订单行（商品信息为下单时快照，优惠按行分摊）
CREATE TABLE `order_item`
(
    `id`              bigint unsigned primary key auto_increment,
    `order_id`        bigint unsigned not null default 0 comment '所属订单ID（order.id）',
    `order_no`        varchar(64)   not null default '' comment '所属订单号（冗余）',
    `sku_id`          bigint unsigned not null default 0 comment '商品SKU ID（goods_sku.id，外部平台商品未同步时为 0）',
    `spu_id`          bigint unsigned not null default 0 comment '商品SPU ID（goods_spu.id）',
    `product_name`    varchar(255)  not null default '' comment '商品名称（下单时快照，对齐 goods_sku.name）',
    `sku_code`        varchar(64)   not null default '' comment 'SKU 编码（下单时快照，对齐 goods_sku.code）',
    `image`           varchar(512)  not null default '' comment '商品图片（下单时快照）',
    `spec`            varchar(256)  not null default '' comment '规格描述（下单时快照）',
    `unit`            varchar(16)   not null default '' comment '计量单位',
    `price`           decimal(12, 2) not null default 0.00 comment '单价（对齐 goods_sku.price）',
    `quantity`        int           not null default 0 comment '购买数量',
    `amount`          decimal(14, 2) not null default 0.00 comment '小计金额 = 单价 × 数量',
    `discount_amount` decimal(14, 2) not null default 0.00 comment '分摊到本行的优惠金额',
    `pay_amount`      decimal(14, 2) not null default 0.00 comment '本行实付金额',
    `refund_amount`   decimal(14, 2) not null default 0.00 comment '本行已退金额',
    `start_date`      date          null comment '使用开始日期（入住日/出行日/有效期起）',
    `end_date`        date          null comment '使用结束日期（离店日/返程日/有效期止）',
    `remark`          varchar(512)  not null default '' comment '备注',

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
    KEY `idx_order_item_order_no` (`order_no`),
    KEY `idx_order_item_sku_id` (`sku_id`),
    KEY `idx_order_item_spu_id` (`spu_id`)
) COMMENT ='订单明细';

-- 订单支付：只记成功的收款（定金+尾款、组合支付会拆多条），pay_no 对齐支付中心 pay_order.pay_no；
-- 未支付 / 支付中 / 失败 / 关闭等过程态留在支付中心 pay_order / pay_request_log，本表不重复留痕
CREATE TABLE `order_payment`
(
    `id`            bigint unsigned primary key auto_increment,
    `order_id`      bigint unsigned not null default 0 comment '所属订单ID（order.id）',
    `order_no`      varchar(64)   not null default '' comment '所属订单号（冗余）',
    `pay_no`        varchar(64)   not null default '' comment '支付单号（pay_order.pay_no，唯一）',
    `channel_code`  varchar(16)   not null default '' comment '支付渠道：WECHAT/ALIPAY/UNIONPAY/MOCK（对齐 pay_channel.type）',
    `pay_method`    varchar(24)   not null default '' comment '支付方式：WECHAT/ALIPAY/UNIONPAY/BANK_CARD/BALANCE/POINT/CASH/OTHER',
    `status`        varchar(24)   not null default 'SUCCESS' comment '收款状态：SUCCESS/PARTIAL_REFUNDED/REFUNDED',
    `amount`        decimal(14, 2) not null default 0.00 comment '支付金额',
    `refund_amount` decimal(14, 2) not null default 0.00 comment '本笔支付已退金额',
    `currency`      varchar(8)    not null default 'CNY' comment '币种：CNY',
    `channel_order_no` varchar(128) not null default '' comment '渠道侧交易号（微信 transaction_id / 支付宝 trade_no）',
    `pay_time`      datetime(3)   null comment '支付成功时间',
    `remark`        varchar(512)  not null default '' comment '备注',
    `org_id`        bigint        null comment '所属组织ID',
    `org_name`      varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（ABNORMAL-对账异常）',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_order_payment_pay_no` (`pay_no`),
    KEY `idx_order_payment_order` (`order_id`, `id`),
    KEY `idx_order_payment_order_no` (`order_no`),
    KEY `idx_order_payment_status` (`status`, `id`),
    KEY `idx_order_payment_channel` (`channel_code`),
    KEY `idx_order_payment_pay_time` (`pay_time`)
) COMMENT ='订单支付';

-- 订单优惠明细：订单上实际生效的每一笔优惠，order_item_id 为空表示整单优惠未分摊到行
CREATE TABLE `order_discount`
(
    `id`            bigint unsigned primary key auto_increment,
    `order_id`      bigint unsigned not null default 0 comment '所属订单ID（order.id）',
    `order_no`      varchar(64)   not null default '' comment '所属订单号（冗余）',
    `order_item_id` bigint unsigned null comment '归属订单行ID（为空表示整单优惠）',
    `type`          varchar(24)   not null default '' comment '优惠类型：COUPON/PROMOTION/MEMBER_PRICE/POINT/FREIGHT/MANUAL/PLATFORM_SUBSIDY/OTHER',
    `bearer`        varchar(16)   not null default '' comment '承担方：PLATFORM/MERCHANT/SUPPLIER/OTHER',
    `code`          varchar(128)  not null default '' comment '优惠标识（券码/活动ID/平台优惠ID）',
    `name`          varchar(128)  not null default '' comment '优惠名称',
    `amount`        decimal(14, 2) not null default 0.00 comment '优惠金额（正数）',
    `rate`          decimal(6, 4) null comment '折扣率（如 0.9000 表示 9 折，满减类为空）',
    `refund_amount` decimal(14, 2) not null default 0.00 comment '该笔优惠已随退款退回的金额',
    `description`   varchar(512)  not null default '' comment '说明',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_order_discount_order` (`order_id`, `id`),
    KEY `idx_order_discount_item` (`order_item_id`),
    KEY `idx_order_discount_code` (`code`)
) COMMENT ='订单优惠明细';
