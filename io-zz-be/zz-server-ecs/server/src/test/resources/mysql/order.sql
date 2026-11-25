-- 订单中心：订单主表 / 订单明细 / 订单支付 / 订单优惠明细 / 操作日志 / 售后单
-- 全新环境初始化用本脚本；存量环境按本文件内各表后的 ALTER TABLE 迁移语句升级。
-- 金额口径：
--   order.total_amount = order.item_amount + order.freight_amount
--   order.pay_amount   = order.total_amount - order.discount_amount
--   order.paid_amount 由 order_payment 汇总回写；order.refund_amount 由退款累计回写
-- 履约口径：order_item.delivery_type 是行级权威（同一订单允许混合履约，不拆单），
--   order.delivery_type 只是由明细聚合出的展示值，不参与地址 / 运费 / 履约判断。
--   order_item.fulfill_no 是本次履约产生的单据号 JSON 数组（权益凭证编码 / 物流单号），由履约发起侧回填；
--   线下服务次数权益行发放完成即置 COMPLETED，快递行由物流签收消息回写，
--   订单主状态再由所有行聚合刷新。
-- 商户 / 门店口径：merchant_id 是归属 / 结算主体，store_id 是履约门店；
--   线下支付渠道门店号按 store_id 回查 merchant_store.code，支付单只存门店ID，编码与名称均不冗余。
-- 表名 order 为 MySQL 保留字，SQL 中一律加反引号（实体 @TableName 同样带反引号）。

-- 订单主表：自有商城订单（外部平台暂不接入，source_platform 当前恒为 SELF）
CREATE TABLE `order`
(
    `id`              bigint unsigned primary key auto_increment,
    `order_no`        varchar(64)   not null default '' comment '订单号（唯一，后端生成，创建后不可变）',
    `source_platform` varchar(24)   not null default 'SELF' comment '订单来源平台：SELF-自有商城（外部平台暂不接入）',
    `merchant_id`     bigint unsigned not null default 0 comment '商户ID（merchant.id，归属 / 结算主体）',
    `store_id`        bigint unsigned not null default 0 comment '门店ID（merchant_store.id，履约 / 对账 / 线下支付门店归属）',
    `trade_scene`     varchar(16)   not null default 'ONLINE' comment '交易场景：ONLINE-线上 / OFFLINE-线下门店',
    `terminal_no`     varchar(64)   not null default '' comment '收银终端号（线下 POS 下单快照）',
    `cashier_id`      bigint        null comment '收银员ID（线下订单，业绩与对账归属）',
    `member_id`       bigint unsigned not null default 0 comment '会员ID（member.id，昵称展示时回查 member）',
    `status`          varchar(24)   not null default 'PENDING' comment '订单状态：PENDING-待支付 / PARTIAL_PAID-部分支付（预售定金已付待补尾款）/ PAID / FULFILLING / SHIPPED / COMPLETED / CANCELLED / CLOSED / REFUNDING / REFUNDED',
    `pay_status`      varchar(24)   not null default 'UNPAID' comment '支付状态：UNPAID/PARTIAL/PAID/PARTIAL_REFUNDED/REFUNDED',
    `currency`        varchar(8)    not null default 'CNY' comment '币种：CNY',
    `item_count`      int           not null default 0 comment '订单行数（明细条数汇总）',
    `total_quantity`  int           not null default 0 comment '商品总件数（明细数量汇总）',
    `item_amount`     decimal(14, 2) not null default 0.00 comment '商品金额（各行小计之和）',
    `freight_amount`  decimal(14, 2) not null default 0.00 comment '运费',
    `discount_amount` decimal(14, 2) not null default 0.00 comment '优惠金额（订单优惠明细之和）',
    `total_amount`    decimal(14, 2) not null default 0.00 comment '订单总金额 = 商品金额 + 运费',
    `pay_amount`      decimal(14, 2) not null default 0.00 comment '应付金额 = 订单总金额 - 优惠金额',
    `paid_amount`     decimal(14, 2) not null default 0.00 comment '实收金额（支付记录汇总回写）',
    `refund_amount`   decimal(14, 2) not null default 0.00 comment '已退金额（退款累计回写）',
    `receiver_address_id` bigint unsigned null comment '收货地址来源ID（member_address.id，快照字段由此复制，便于回溯）',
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
    `expire_time`     datetime(3)   null comment '待支付超时时间（到点由关单任务置为 CLOSED，对齐 pay_order.expire_time）',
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
    KEY `idx_order_store` (`store_id`, `id`),
    KEY `idx_order_create_time` (`create_time`)
) COMMENT ='订单主表';

-- 订单明细：订单行（商品信息为下单时快照，优惠按行分摊）
CREATE TABLE `order_item`
(
    `id`              bigint unsigned primary key auto_increment,
    `order_id`        bigint unsigned not null default 0 comment '所属订单ID（order.id）',
    `order_no`        varchar(64)   not null default '' comment '所属订单号（冗余）',
    `order_item_no`   varchar(64)   not null default '' comment '订单明细单号（唯一，后端生成，创建后不可变；履约关联锚点）',
    `sku_id`          bigint unsigned not null default 0 comment '商品SKU ID（goods_spu_sku.id，外部平台商品未同步时为 0）',
    `spu_id`          bigint unsigned not null default 0 comment '商品SPU ID（goods_spu.id）',
    `product_name`    varchar(255)  not null default '' comment '商品名称（下单时快照，对齐 goods_spu_sku.md_sku_name）',
    `sku_code`        varchar(64)   not null default '' comment 'SKU 编码（下单时快照，对齐 goods_spu_sku.md_sku_code）',
    `image`           varchar(512)  not null default '' comment '商品图片（下单时快照）',
    `spec`            varchar(256)  not null default '' comment '规格描述（下单时快照）',
    `unit`            varchar(16)   not null default '' comment '计量单位',
    `price`           decimal(12, 2) not null default 0.00 comment '单价（对齐 goods_spu_sku.price）',
    `quantity`        int           not null default 0 comment '购买数量',
    `amount`          decimal(14, 2) not null default 0.00 comment '小计金额 = 单价 × 数量',
    `discount_amount` decimal(14, 2) not null default 0.00 comment '分摊到本行的优惠金额',
    `pay_amount`      decimal(14, 2) not null default 0.00 comment '本行实付金额',
    `refund_amount`   decimal(14, 2) not null default 0.00 comment '本行已退金额',
    `start_date`      date          null comment '使用开始日期（入住日/出行日/有效期起）',
    `end_date`        date          null comment '使用结束日期（离店日/返程日/有效期止）',
    `remark`          varchar(512)  not null default '' comment '备注',
    `item_type`       varchar(16)   not null default 'PHYSICAL' comment '明细商品类型（下单时快照）：PHYSICAL 实物 / BENEFIT 权益商品（后续券/会员卡在此扩展）',
    `deliver_code`    varchar(64)   not null default '' comment '交付编码：编码域由 delivery_type 决定；VIRTUAL→member_benefit_rule.code(下单快照 goods_spu_sku.deliver_code)，EXPRESS→物流供应商类型 name(对齐 tms_supplier.type，如 SF/MOCK)，PICKUP/VERIFY→空串',
    `delivery_type`   varchar(16)   not null default 'PICKUP' comment '本行履约方式（行级权威，建单后不可变）：EXPRESS-快递发货 / PICKUP-门店自提 / VERIFY-到店核销 / VIRTUAL-虚拟发货（权益商品恒为此值）',
    `fulfill_status`  varchar(16)   not null default 'PENDING' comment '行履约状态（各行独立流转）：PENDING 待履约 / FULFILLING 履约中 / COMPLETED 已履约',
    `fulfill_no`      json          null comment '履约单号 JSON 数组（履约发起侧回填，非空后不再改写）：VIRTUAL→N 个 member_benefit.code（N=quantity）/ EXPRESS→[tms_express_order.express_order_no] / PICKUP|VERIFY→N 个线下服务次数权益 member_benefit.code；供外部单据消息反查本行',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_order_item_no` (`order_item_no`),
    KEY `idx_order_item_order_id` (`order_id`),
    KEY `idx_order_item_order_no` (`order_no`),
    KEY `idx_order_item_sku_id` (`sku_id`),
    KEY `idx_order_item_spu_id` (`spu_id`),
    KEY `idx_order_item_fulfill_status` (`fulfill_status`),
    KEY `idx_order_item_deliver_code` (`deliver_code`)
) COMMENT ='订单明细';

-- 存量库升级（全新环境无需执行）：订单行改为交付编码快照，履约发放以快照为准，不实时回查 SKU。
-- 0) 前置：ProductType.VIRTUAL 枚举已删除，item_type='VIRTUAL' 的历史行会反序列化失败，必须先确认并人工归类：
--    select count(*) from `order_item` where `item_type` = 'VIRTUAL';
-- 1) 上一版已加过 benefit_rule_id（存 member_benefit_rule.id）时，改列类型并按 code 回填：
-- alter table `order_item`
--     change column `benefit_rule_id` `deliver_code` varchar(64) not null default '' comment '交付物编码快照';
-- update `order_item` oi join `member_benefit_rule` r on r.id = cast(oi.deliver_code as unsigned)
--     set oi.deliver_code = r.code where oi.item_type = 'BENEFIT';
-- update `order_item` set `deliver_code` = '' where `item_type` <> 'BENEFIT';
-- alter table `order_item` drop key `idx_order_item_benefit_rule_id`, add key `idx_order_item_deliver_code` (`deliver_code`);
-- 2) 全新环境 / 从未加过旧列时：
-- alter table `order_item`
--     add column `deliver_code` varchar(64) not null default '' comment '交付物编码快照' after `item_type`,
--     add key `idx_order_item_deliver_code` (`deliver_code`);
-- alter table `order_item`
--     modify column `item_type` varchar(16) not null default 'PHYSICAL' comment '明细商品类型（下单时快照）：PHYSICAL 实物 / BENEFIT 权益商品（后续券/会员卡在此扩展）',
--     modify column `delivery_type` varchar(16) not null default 'PICKUP' comment '本行履约方式（行级权威，建单后不可变）：EXPRESS-快递发货 / PICKUP-门店自提 / VERIFY-到店核销 / VIRTUAL-虚拟发货（权益商品恒为此值）';
-- 3) 快递发货行(EXPRESS)的 deliver_code 改为记录物流供应商类型 name（对齐 tms_supplier.type）：
--    仅数据含义与列注释变化，字段类型 / 长度 / 索引均不变，无需 DDL；存量 EXPRESS 行按实际承运商补值：
-- update `order_item` set `deliver_code` = 'SF' where `delivery_type` = 'EXPRESS' and `deliver_code` = '';
-- 4) 订单行新增履约单号（JSON 数组；存量行保持 NULL，由后续履约事件回填；不建索引，消息按 order_id 加载明细后在内存匹配）。
--    从未加过该列的环境：
-- alter table `order_item`
--     add column `fulfill_no` json null comment '履约单号 JSON 数组：VIRTUAL→N 个 member_benefit.code / EXPRESS→[express_order_no] / PICKUP|VERIFY→null；履约事件回填' after `fulfill_status`;
--    已按上一版加过 `fulfill_no varchar(512)`（英文逗号分隔）的环境：逗号串不是合法 JSON，直接 MODIFY 会失败。
--    4a) 无历史值需保留（推荐）：先备份，再删列重建，历史行靠重跑履约 / 人工补录：
-- alter table `order_item` drop column `fulfill_no`;
-- alter table `order_item`
--     add column `fulfill_no` json null comment '履约单号 JSON 数组：VIRTUAL→N 个 member_benefit.code / EXPRESS→[express_order_no] / PICKUP|VERIFY→null' after `fulfill_status`;
--    4b) 需把历史逗号串转成 JSON 数组，先改写数据再改列类型：
-- update `order_item`
--     set `fulfill_no` = concat('["', replace(`fulfill_no`, ',', '","'), '"]')
--     where `fulfill_no` is not null and `fulfill_no` <> '';
-- update `order_item` set `fulfill_no` = null where `fulfill_no` = '';
-- alter table `order_item`
--     modify column `fulfill_no` json null comment '履约单号 JSON 数组：VIRTUAL→N 个 member_benefit.code / EXPRESS→[express_order_no] / PICKUP|VERIFY→null';
-- 5) 订单明细新增业务单号 order_item_no（履约关系锚点，存量行需回填）。
--    注意：不能「加列 + 加唯一键」一步做完，加列后存量行全是 default ''，直接建唯一键会冲突；
--    必须按「加列 → 回填 → 加唯一键」三步执行。
-- alter table `order_item`
--     add column `order_item_no` varchar(64) not null default '' comment '订单明细单号（唯一，后端生成，创建后不可变；履约关联锚点）' after `order_no`;
-- update `order_item` set `order_item_no` = concat('OI', `id`) where `order_item_no` = '';
-- alter table `order_item`
--     add unique key `uk_order_item_no` (`order_item_no`);
--    回填后建议核对：select count(*) from `order_item` where `order_item_no` = '';

-- 订单支付：只记成功的收款（定金+尾款、组合支付会拆多条），pay_no 对齐支付中心 pay_order.pay_no；
-- 未支付 / 支付中 / 失败 / 关闭等过程态留在支付中心 pay_order / pay_request_log，本表不重复留痕
CREATE TABLE `order_payment`
(
    `id`            bigint unsigned primary key auto_increment,
    `order_id`      bigint unsigned not null default 0 comment '所属订单ID（order.id）',
    `order_no`      varchar(64)   not null default '' comment '所属订单号（冗余）',
    `pay_no`        varchar(64)   not null default '' comment '支付单号（pay_order.pay_no，唯一）',
    `channel_type`  varchar(16)   null comment '支付渠道类型：WECHAT/ALIPAY/UNIONPAY/MOCK（对齐 pay_channel.type）',
    `channel_code`  varchar(32)   not null default '' comment '支付渠道编码（渠道配置快照，对齐 pay_channel.code，如 wxpay-mini）',
    `pay_scene`     varchar(16)   null comment '渠道支付场景快照（对齐 pay_order.pay_scene）：JSAPI/MINI/APP/H5/NATIVE/MICRO_PAY',
    `merchant_id`   bigint unsigned not null default 0 comment '商户ID快照（merchant.id，对齐 pay_order.merchant_id，归属 / 结算主体）',
    `store_id`      bigint unsigned not null default 0 comment '门店ID快照（merchant_store.id，对齐 pay_order.store_id）',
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
    KEY `idx_order_payment_merchant` (`merchant_id`, `id`),
    KEY `idx_order_payment_store` (`store_id`, `id`),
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

-- 订单 / 售后单操作日志：只追加不修改（append-only），状态流转与人工操作都留痕；
-- ref_type + ref_id 标识归属单据（ORDER-订单 / AFTER_SALE-售后单），order_id / order_no 冗余关联订单，便于按订单查全链路日志；
-- 售后单日志的 from_status / to_status 留空，状态变化写入 content；
-- 操作人取基类 creator / creator_id，modifier / modify_time 仅为表结构统一保留，写入后不再更新
CREATE TABLE `order_log`
(
    `id`          bigint unsigned primary key auto_increment,
    `ref_type`    varchar(16)   not null default 'ORDER' comment '归属单据类型：ORDER-订单 / AFTER_SALE-售后单',
    `ref_id`      bigint unsigned not null default 0 comment '归属单据ID（order.id / order_after_sale.id）',
    `order_id`    bigint unsigned not null default 0 comment '关联订单ID（order.id；售后单日志也一并冗余，便于按订单检索）',
    `order_no`    varchar(64)   not null default '' comment '关联订单号（冗余，便于按单号追溯）',
    `action`      varchar(24)   not null comment '操作类型：CREATE/PAY/CANCEL/CLOSE/SHIP/CONFIRM/COMPLETE/REFUND/VERIFY/UPDATE/REMARK/AFTER_SALE_APPLY/APPROVE/REJECT/RETURN_SHIP/RETURN_RECEIVE/EXCHANGE_SEND/AFTER_SALE_CLOSE/AFTER_SALE_COMPLETE',
    `from_status` varchar(24)   null comment '变更前订单状态（非状态类操作、售后单日志为空）',
    `to_status`   varchar(24)   null comment '变更后订单状态（非状态类操作、售后单日志为空）',
    `content`     varchar(512)  not null default '' comment '日志摘要',
    `log_time`    datetime(3)   null comment '日志时间',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id（操作人id）',
    `creator`     varchar(64)   not null comment '创建者（操作人）',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_order_log_ref` (`ref_type`, `ref_id`, `id`),
    KEY `idx_order_log_order` (`order_id`, `id`),
    KEY `idx_order_log_no` (`order_no`),
    KEY `idx_order_log_time` (`log_time`)
) COMMENT ='订单 / 售后单操作日志（按 ref_type + ref_id 归属）';

-- 存量库升级（全新环境无需执行）：历史日志全部归属订单，回填 ref_type / ref_id
-- alter table `order_log`
--     add column `ref_type` varchar(16) not null default 'ORDER' comment '归属单据类型：ORDER-订单 / AFTER_SALE-售后单' after `id`,
--     add column `ref_id` bigint unsigned not null default 0 comment '归属单据ID（order.id / order_after_sale.id）' after `ref_type`,
--     add key `idx_order_log_ref` (`ref_type`, `ref_id`, `id`);
-- update `order_log` set `ref_type` = 'ORDER', `ref_id` = `order_id` where `ref_id` = 0;

-- 存量库升级（仅同步 action 列注释，无列 / 索引 / 约束变更，全新环境无需执行）：
-- alter table `order_log` modify column `action` varchar(24) not null
--   comment '操作类型：CREATE/PAY/CANCEL/CLOSE/SHIP/CONFIRM/COMPLETE/REFUND/VERIFY/UPDATE/REMARK/AFTER_SALE_APPLY/APPROVE/REJECT/RETURN_SHIP/RETURN_RECEIVE/EXCHANGE_SEND/AFTER_SALE_CLOSE/AFTER_SALE_COMPLETE';

-- 售后单：覆盖取消订单 / 仅退款 / 退货退款 / 换货四类逆向交易，独立于订单生命周期
CREATE TABLE `order_after_sale`
(
    `id`                       bigint unsigned primary key auto_increment,
    `after_sale_no`            varchar(64)    not null default '' comment '售后单号（唯一，后端生成，创建后不可变）',
    `order_id`                 bigint unsigned not null default 0 comment '关联订单ID（order.id）',
    `order_no`                 varchar(64)    not null default '' comment '关联订单号（冗余，便于按单号追溯）',
    `member_id`                bigint unsigned not null default 0 comment '会员ID（member.id，冗余）',
    `merchant_id`              bigint unsigned not null default 0 comment '商户ID（merchant.id，冗余）',
    `store_id`                 bigint unsigned not null default 0 comment '门店ID（merchant_store.id，冗余，便于按门店查售后）',
    `type`                     varchar(24)    not null default 'REFUND' comment '售后类型：CANCEL-取消订单 / REFUND-仅退款 / RETURN_REFUND-退货退款 / EXCHANGE-换货',
    `status`                   varchar(24)    not null default 'APPLYING' comment '售后状态：APPLYING-待审核 / APPROVED-已同意 / REJECTED-已拒绝 / WAITING_RETURN-待寄回 / RETURNED-已寄回 / REFUNDING-退款中 / EXCHANGING-换货处理中 / COMPLETED-已完成 / CLOSED-已关闭',
    `reason_type`              varchar(24)    not null default 'OTHER' comment '申请原因类型：NOT_WANT/QUALITY/WRONG_DAMAGED/SIZE/LOGISTICS/OTHER',
    `reason`                   varchar(512)   not null default '' comment '申请原因描述（自由文本）',
    `images`                   json           null comment '凭证图片（JSON 数组，最多 9 张）',
    `apply_quantity`           int            not null default 0 comment '申请件数（按明细数量汇总）',
    `refund_amount`            decimal(14, 2) not null default 0.00 comment '申请退款金额（按明细退款金额汇总）',
    `actual_refund_amount`     decimal(14, 2) not null default 0.00 comment '实际退款金额（退款执行后回写）',
    `pay_no`                   varchar(64)    not null default '' comment '原支付单号（退款时定位支付中心支付单）',
    `refund_no`                varchar(64)    not null default '' comment '退款单号（退款执行后回写，对齐 pay_refund.refund_no）',
    `return_logistics_company` varchar(64)    not null default '' comment '退回物流公司（退货退款 / 换货）',
    `return_logistics_no`      varchar(64)    not null default '' comment '退回物流单号',
    `return_time`              datetime(3)    null comment '买家寄回时间',
    `exchange_logistics_company` varchar(64)  not null default '' comment '换货发出物流公司',
    `exchange_logistics_no`    varchar(64)    not null default '' comment '换货发出物流单号',
    `exchange_send_time`       datetime(3)    null comment '换货发出时间',
    `exchange_order_no`        varchar(64)    not null default '' comment '换货产生的新订单号',
    `audit_time`               datetime(3)    null comment '审核时间',
    `auditor_id`               bigint         null comment '审核人ID',
    `auditor`                  varchar(64)    null comment '审核人',
    `audit_remark`             varchar(512)   not null default '' comment '审核备注（拒绝原因 / 处理说明）',
    `cancel_reason`            varchar(512)   not null default '' comment '撤销原因（用户主动关闭售后）',
    `remark`                   varchar(512)   not null default '' comment '备注',
    `apply_time`               datetime(3)    null comment '申请时间（建单即填）',
    `finish_time`              datetime(3)    null comment '完成时间（退款成功 / 换货发出）',
    `close_time`               datetime(3)    null comment '关闭时间（撤销 / 超时未处理）',
    `org_id`                   bigint         null comment '所属组织ID',
    `org_name`                 varchar(64)    null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（ABNORMAL-异常单）',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_after_sale_no` (`after_sale_no`),
    KEY `idx_after_sale_order` (`order_id`, `id`),
    KEY `idx_after_sale_no` (`order_no`),
    KEY `idx_after_sale_member` (`member_id`),
    KEY `idx_after_sale_merchant` (`merchant_id`),
    KEY `idx_after_sale_store` (`store_id`, `id`),
    KEY `idx_after_sale_status` (`status`, `id`),
    KEY `idx_after_sale_apply_time` (`apply_time`)
) COMMENT ='售后单';

-- 售后明细：售后单上的商品行（含换货目标 SKU）
CREATE TABLE `order_after_sale_item`
(
    `id`             bigint unsigned primary key auto_increment,
    `after_sale_id`  bigint unsigned not null default 0 comment '所属售后单ID（order_after_sale.id）',
    `after_sale_no`  varchar(64)    not null default '' comment '所属售后单号（冗余）',
    `order_id`       bigint unsigned not null default 0 comment '关联订单ID（冗余）',
    `order_no`       varchar(64)    not null default '' comment '关联订单号（冗余）',
    `order_item_id`  bigint unsigned not null default 0 comment '关联订单明细ID（order_item.id）',
    `sku_id`         bigint unsigned not null default 0 comment '商品SKU ID（下单时快照）',
    `spu_id`         bigint unsigned not null default 0 comment '商品SPU ID（下单时快照，冗余便于聚合统计）',
    `product_name`   varchar(256)   not null default '' comment '商品名称（下单时快照）',
    `sku_code`       varchar(64)    not null default '' comment 'SKU 编码（下单时快照）',
    `image`          varchar(512)  not null default '' comment '商品图片（下单时快照）',
    `spec`           varchar(256)   not null default '' comment '规格描述（下单时快照）',
    `price`          decimal(14, 2) not null default 0.00 comment '单价（下单时快照）',
    `quantity`       int            not null default 0 comment '申请售后数量（退 / 换的数量）',
    `refund_amount`  decimal(14, 2) not null default 0.00 comment '本行退款金额（换货为 0）',
    `exchange_sku_id` bigint unsigned null comment '换货目标 SKU ID（为空表示本行只退不换）',
    `exchange_quantity` int         null comment '换货目标数量（exchange_sku_id 非空时有效）',
    `remark`         varchar(512)   not null default '' comment '备注',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_after_sale_item_as` (`after_sale_id`, `id`),
    KEY `idx_after_sale_item_order_item` (`order_item_id`),
    KEY `idx_after_sale_item_exchange_sku` (`exchange_sku_id`)
) COMMENT ='售后明细';
