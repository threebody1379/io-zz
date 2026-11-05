-- 商品分类（树形）：parentId 指向上级分类（根节点为 null），idPath 记录祖先 id 链（分号包裹、含自身，如 ;1;5;），
-- 子孙范围用 id_path LIKE '%;rootId;%' 一次命中，祖先链用分号拆解；上级分类创建后不可修改，idPath 只在创建时计算一次
CREATE TABLE `goods_category`
(
    `id`         bigint unsigned primary key auto_increment,
    `code`       varchar(64)   not null default '' comment '分类编码（唯一）',
    `name`       varchar(128)  not null default '' comment '分类名称',
    `icon`       varchar(512)  not null default '' comment '分类图标URL',
    `parent_id`  bigint unsigned null default null comment '上级分类ID，根节点为 null',
    `id_path`    varchar(512)  not null default '' comment '祖先id链（分号包裹、含自身），如 ;1;5;',
    `priority`   int           not null default 0 comment '显示顺序（升序）',
    `status`     varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`     bigint        null comment '所属组织ID',
    `org_name`   varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_goods_category_code` (`code`),
    KEY `idx_goods_category_parent_id` (`parent_id`),
    KEY `idx_goods_category_status` (`status`)
) COMMENT ='商品分类（树形）';

-- 商品品牌：平级基础数据，code 唯一且创建后不可变，first_letter 取名称首字母大写便于按字母检索
CREATE TABLE `goods_brand`
(
    `id`           bigint unsigned primary key auto_increment,
    `code`         varchar(64)   not null default '' comment '品牌编码（唯一）',
    `name`         varchar(128)  not null default '' comment '品牌名称',
    `logo`         varchar(512)  not null default '' comment '品牌Logo URL',
    `first_letter` varchar(4)    not null default '' comment '品牌首字母（大写A-Z，便于按字母检索）',
    `description`  varchar(512)  not null default '' comment '品牌描述',
    `priority`     int           not null default 0 comment '显示顺序（升序）',
    `status`       varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`       bigint        null comment '所属组织ID',
    `org_name`     varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_goods_brand_code` (`code`),
    KEY `idx_goods_brand_name` (`name`),
    KEY `idx_goods_brand_first_letter` (`first_letter`),
    KEY `idx_goods_brand_status` (`status`)
) COMMENT ='商品品牌';

-- 商品属性：属性定义（后续可挂到分类 / SPU / SKU 上）。
-- type 决定录入方式（INPUT 手工录入 / SELECT 单选 / MULTI_SELECT 多选）；options 存 SELECT/MULTI_SELECT 的选项（JSON）；
-- scope 表示适用范围（CATEGORY / SPU / SKU）；is_required 是否必填；is_sku 是否销售属性（决定 SKU 维度）。
CREATE TABLE `goods_attr`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)     not null default '' comment '属性编码（全局唯一）',
    `name`          varchar(128)    not null default '' comment '属性名称（如 颜色、尺寸）',
    `type`          varchar(16)     not null default 'INPUT' comment '录入方式：INPUT / SELECT / MULTI_SELECT',
    `options`       json            null comment '选项（type 为 SELECT/MULTI_SELECT 时生效，JSON 数组，每项含 value/label）',
    `scopes`        json            null comment '适用范围（可多选）：CATEGORY / SPU / SKU，JSON 数组',
    `priority`      int             not null default 0 comment '显示顺序（升序）',
    `status`        varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`        bigint          null comment '所属组织ID',
    `org_name`      varchar(64)     null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_goods_attr_code` (`code`),
    KEY `idx_goods_attr_type` (`type`),
    KEY `idx_goods_attr_status` (`status`)
) COMMENT ='商品属性（供分类 / SPU / SKU 挂载）';

-- 商品 SPU（标准产品单元）：承载分类 / 品牌 / 基础信息，一个 SPU 下挂多个 SKU（按销售属性组合）。
-- category_id / brand_id 关联分类与品牌，名称冗余便于列表展示与过滤；idPath 不涉及（平级）；
-- detail 存富文本 HTML（图文详情），由前端富文本编辑器录入，清空时写空串。
CREATE TABLE `goods_spu`
(
    `id`           bigint unsigned primary key auto_increment,
    `code`         varchar(64)   not null default '' comment 'SPU编码（唯一）',
    `name`         varchar(255)  not null default '' comment 'SPU名称（商品标题）',
    `category_id`  bigint unsigned null default null comment '所属分类ID',
    `category_name` varchar(128) null default null comment '所属分类名称（冗余，便于展示/过滤）',
    `brand_id`     bigint unsigned null default null comment '所属品牌ID',
    `brand_name`   varchar(128)  null default null comment '所属品牌名称（冗余）',
    `image`        varchar(512)  not null default '' comment '商品主图URL',
    `description`  varchar(1024) not null default '' comment '商品描述',
    `detail`       longtext      null comment '图文详情（富文本 HTML，商品详情页展示）',
    `priority`     int           not null default 0 comment '显示顺序（升序）',
    `status`       varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`       bigint        null comment '所属组织ID',
    `org_name`     varchar(64)   null comment '所属组织名称',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_goods_spu_code` (`code`),
    KEY `idx_goods_spu_category_id` (`category_id`),
    KEY `idx_goods_spu_brand_id` (`brand_id`),
    KEY `idx_goods_spu_status` (`status`)
) COMMENT ='商品SPU（标准产品单元，承载分类/品牌/基础信息，下挂多个SKU）';

-- 商品 SKU（库存量单位）：按销售属性组合出的具体可售变体，归属于一个 SPU。
-- spu_id 关联 SPU；分类/品牌信息从 SPU 冗余过来便于列表展示与过滤；price/stock 为销售核心字段；
-- 销售属性取值不落本表，统一存于 goods_attr_ref（ref_type='SKU', ref_id=sku_id）。
CREATE TABLE `goods_sku`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment 'SKU编码（唯一）',
    `name`          varchar(255)  not null default '' comment 'SKU名称（含规格，如 iPhone15 黑色 256G）',
    `spu_id`        bigint unsigned not null comment '所属SPU ID',
    `spu_name`      varchar(255)  null default null comment '所属SPU名称（冗余）',
    `category_id`   bigint unsigned null default null comment '所属分类ID（冗余SPU）',
    `category_name` varchar(128)  null default null comment '所属分类名称（冗余）',
    `brand_id`      bigint unsigned null default null comment '所属品牌ID（冗余SPU）',
    `brand_name`    varchar(128)  null default null comment '所属品牌名称（冗余）',
    `image`         varchar(512)  not null default '' comment 'SKU图片URL',
    `price`         decimal(12, 2) not null default 0.00 comment '销售价（元）',
    `market_price`  decimal(12, 2) null default null comment '市场价（元，划线价）',
    `priority`      int           not null default 0 comment '显示顺序（升序）',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `org_id`        bigint        null comment '所属组织ID',
    `org_name`      varchar(64)   null comment '所属组织名称',
    `type`          varchar(16)   not null default 'PHYSICAL' comment '商品类型：PHYSICAL 实物 / BENEFIT 权益商品（后续 COUPON 券 / MEMBER_CARD 会员卡在此扩展）',
    `delivery_methods` json          null comment '支持的履约方式（JSON 数组，存 DeliveryType 编码：EXPRESS 快递/PICKUP 自提/VERIFY 核销/VIRTUAL 虚拟发货；空表示按商品类型缺省）',
    `deliver_code` varchar(64)   not null default '' comment '交付物编码：BENEFIT 时为 member_benefit_rule.code，其它类型恒为空串；后续券/会员卡复用本字段，由 type 区分编码域；quantity=N 发 N 份独立交付物',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_goods_sku_code` (`code`),
    KEY `idx_goods_sku_spu_id` (`spu_id`),
    KEY `idx_goods_sku_category_id` (`category_id`),
    KEY `idx_goods_sku_brand_id` (`brand_id`),
    KEY `idx_goods_sku_status` (`status`),
    KEY `idx_goods_sku_deliver_code` (`deliver_code`)
) COMMENT ='商品SKU（按销售属性组合出的具体可售变体，销售属性值存于 goods_attr_ref）';

-- 存量库升级（全新环境无需执行）：
-- 0) 前置：ProductType.VIRTUAL 枚举已删除，type='VIRTUAL' 的存量行会反序列化失败，必须先确认并人工归类：
--    select count(*) from `goods_sku` where `type` = 'VIRTUAL';
-- 1) 上一版已加过 benefit_rule_id（存 member_benefit_rule.id）时，改列类型并按 code 回填：
-- alter table `goods_sku`
--     change column `benefit_rule_id` `deliver_code` varchar(64) not null default '' comment '交付物编码';
-- update `goods_sku` s join `member_benefit_rule` r on r.id = cast(s.deliver_code as unsigned)
--     set s.deliver_code = r.code where s.type = 'BENEFIT';
-- update `goods_sku` set `deliver_code` = '' where `type` <> 'BENEFIT';
-- alter table `goods_sku` drop key `idx_goods_sku_benefit_rule_id`, add key `idx_goods_sku_deliver_code` (`deliver_code`);
-- 2) 全新环境 / 从未加过旧列时：
-- alter table `goods_sku`
--     add column `deliver_code` varchar(64) not null default '' comment '交付物编码' after `delivery_methods`,
--     add key `idx_goods_sku_deliver_code` (`deliver_code`);
-- alter table `goods_sku`
--     modify column `type` varchar(16) not null default 'PHYSICAL' comment '商品类型：PHYSICAL 实物 / BENEFIT 权益商品（后续 COUPON 券 / MEMBER_CARD 会员卡在此扩展）';

-- 商品属性关联值（通用）：属性定义（goods_attr）实际挂到 CATEGORY / SPU / SKU 上的取值。
-- ref_type 标识挂载对象类型，ref_id 为对象主键（如 spu_id / sku_id）；attr_id 关联属性定义，
-- attr_code/attr_name 冗余便于查询展示；attr_value 存实际值（SELECT/MULTI_SELECT 存选项 code，INPUT 存手工文本）。
-- MULTI_SELECT 一个属性可多行（同一 ref_id + attr_id 多条）。
CREATE TABLE `goods_attr_ref`
(
    `id`         bigint unsigned primary key auto_increment,
    `ref_type`   varchar(16)   not null default '' comment '关联对象类型：CATEGORY / SPU / SKU',
    `ref_id`     bigint unsigned not null comment '关联对象ID（如 spu_id / sku_id）',
    `attr_id`    bigint unsigned not null comment '属性ID（goods_attr.id）',
    `attr_code`  varchar(64)   not null default '' comment '属性编码（冗余，便于查询展示）',
    `attr_name`  varchar(128)  not null default '' comment '属性名称（冗余）',
    `attr_value` varchar(512)  not null default '' comment '属性值（SELECT/MULTI_SELECT 存选项 code；INPUT 存手工文本）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_goods_attr_ref_ref` (`ref_type`, `ref_id`),
    KEY `idx_goods_attr_ref_attr_id` (`attr_id`)
) COMMENT ='商品属性关联值（通用：属性定义挂到 CATEGORY/SPU/SKU 上的实际取值）';

-- 商品附件：上传的图片 / 视频等文件，直接归属某个对象（biz_type=SPU/SKU/CATEGORY + ref_id）。
-- file_type 区分文件类型（IMAGE 图片 / VIDEO 视频），url 为访问地址；不单独建关联表。
CREATE TABLE `goods_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `name`        varchar(255)  not null default '' comment '附件名称（便于展示/检索）',
    `ref_type`    varchar(16)   not null comment '归属对象类型：SPU / SKU / CATEGORY',
    `ref_id`      bigint unsigned not null comment '归属对象ID（spu_id / sku_id / category_id）',
    `file_type`   varchar(16)   not null default 'IMAGE' comment '文件类型：IMAGE 图片 / VIDEO 视频',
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
    KEY `idx_goods_attachment_ref` (`ref_type`, `ref_id`),
    KEY `idx_goods_attachment_status` (`status`)
) COMMENT ='商品附件（图片/视频等，直接归属 SPU/SKU/CATEGORY）';
