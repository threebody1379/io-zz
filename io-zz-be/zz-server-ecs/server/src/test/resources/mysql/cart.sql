-- 购物车：会员按门店聚合的选购暂存，是下单的唯一来源。
-- 预结算（/cart/settle）与下单复用同一套计算：SKU 快照 + 按 SKU 解析行履约方式 + 运费占位 0 + 优惠透传。
-- 勾选（selected）用 feature 位 SELECTED（1L<<0）表达，结算 / 下单只处理已勾选项；
-- 下单成功后由 order CREATE 动作按 cartItemIds 清除对应购物车项。
-- supplier_type 为行级承运商覆盖（对齐 tms_supplier.type），空表示下单时按「启用且已装配」的档案解析；
-- 前端收银台据此逐行选择，预结算与下单共用该值保证口径一致。

CREATE TABLE `cart_item`
(
    `id`            bigint unsigned primary key auto_increment,
    `member_id`     bigint unsigned not null default 0 comment '会员ID（member.id）',
    `store_id`      bigint unsigned not null default 0 comment '门店ID（merchant_store.id；租户隔离由 tenant_id 独立承担，不能用门店ID覆写）',
    `sku_id`        bigint unsigned not null default 0 comment '商品SKU ID（goods_spu_sku.id）',
    `quantity`      int           not null default 0 comment '购买数量',
    `delivery_type` varchar(16)   null comment '本行履约方式覆盖（可选，空表示按下单时推导；枚举 name 对齐 Sku.DeliveryType：EXPRESS/PICKUP/VERIFY/VIRTUAL）',
    `supplier_type` varchar(16)   null comment '本行承运商覆盖（可选，空表示下单时按启用且已装配的供应商档案解析；枚举 name 对齐 tms_supplier.type：SF/MOCK）',
    `remark`        varchar(512)  not null default '' comment '行备注',

    `tenant_id`   bigint        not null default 0 comment '租户（与 DataIsolationContext 同源）',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位：SELECTED(1<<0)-已勾选',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_cart_item_member` (`member_id`, `store_id`, `id`),
    KEY `idx_cart_item_store` (`store_id`, `id`),
    KEY `idx_cart_item_sku` (`sku_id`)
) COMMENT ='购物车明细（按会员+门店聚合的选购暂存，下单的唯一来源）';
