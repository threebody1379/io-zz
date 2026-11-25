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

-- 品牌已迁至 MDM 主数据（md_brand）；ECS goods_spu.brand_id 直接引用 md_brand.id，不再建 goods_brand 表。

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

-- 商品 SPU（销售层）：承载分类 / 销售基础信息，一个 SPU 下挂多个销售 SKU 绑定（goods_spu_sku）。
-- category_id 为 ECS 本地分类，brand_id 引用 MDM 品牌 md_brand.id（名称冗余便于展示/过滤）；
-- detail 存富文本 HTML（图文详情），由前端富文本编辑器录入，清空时写空串。
CREATE TABLE `goods_spu`
(
    `id`           bigint unsigned primary key auto_increment,
    `code`         varchar(64)   not null default '' comment 'SPU编码（唯一）',
    `name`         varchar(255)  not null default '' comment 'SPU名称（商品标题）',
    `category_id`  bigint unsigned null default null comment '所属分类ID',
    `category_name` varchar(128) null default null comment '所属分类名称（冗余，便于展示/过滤）',
    `brand_id`     bigint unsigned null default null comment '所属品牌ID（md_brand.id）',
    `brand_name`   varchar(128)  null default null comment '所属品牌名称（冗余，来自 MDM）',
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

-- SPU 销售 SKU 绑定：把 MDM 的 SKU（md_sku.id）挂到 ECS 的 SPU 上，独立维护销售价 / 履约策略。
-- md_sku_code/name/spec/image 是绑定时从主数据冗余的快照（非真源，不自动回写）；
-- 同一 MDM SKU 可绑定到多个 SPU，本表 id 才是购物车 / 订单引用的商品 SKU ID；
-- 销售属性取值不落本表，统一存于 goods_attr_ref（ref_type='SPU_SKU', ref_id=goods_spu_sku.id）。
CREATE TABLE `goods_spu_sku`
(
    `id`              bigint unsigned primary key auto_increment,
    `spu_id`          bigint unsigned not null comment '所属SPU ID（goods_spu.id）',
    `md_sku_id`       bigint unsigned not null comment 'MDM SKU身份（md_sku.id）',
    `md_sku_code`     varchar(64)   not null default '' comment 'MDM SKU编码快照（可重复）',
    `md_sku_name`     varchar(255)  not null default '' comment 'MDM SKU名称快照',
    `md_sku_spec`     varchar(128)  null default null comment 'MDM SKU规格快照',
    `md_sku_image`    varchar(512)  null default null comment 'MDM SKU主图快照',
    `price`           decimal(12, 2) not null default 0.00 comment '销售价（元，电商域独立口径）',
    `market_price`    decimal(12, 2) null default null comment '市场价（元，划线价）',
    `priority`        int           not null default 0 comment '显示顺序（升序）',
    `status`          varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `type`            varchar(16)   not null default 'PHYSICAL' comment '商品类型：PHYSICAL 实物 / BENEFIT 权益商品（新增时按 MDM 物料类型推导）',
    `delivery_methods` json          null comment '支持的履约方式（JSON 数组，存 DeliveryType 编码；空表示按商品类型缺省）',
    `deliver_code`    varchar(64)   not null default '' comment '交付物编码：BENEFIT 时为 member_benefit_rule.code，其它类型恒为空串',
    `org_id`          bigint        null comment '所属组织ID（冗余SPU）',
    `org_name`        varchar(64)   null comment '所属组织名称（冗余SPU）',

    `tenant_id`   bigint        not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json          null comment '额外信息, 使用json便于查询',
    `creator_id`  bigint        not null comment '创建者id',
    `creator`     varchar(64)   not null comment '创建者',
    `create_time` datetime(3)   not null default current_timestamp(3),
    `modifier_id` bigint        null comment '更新者id',
    `modifier`    varchar(64)   null comment '更新者',
    `modify_time` datetime(3)   not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_goods_spu_sku_spu_id` (`spu_id`),
    KEY `idx_goods_spu_sku_md_sku_id` (`md_sku_id`),
    KEY `idx_goods_spu_sku_status` (`status`),
    KEY `idx_goods_spu_sku_deliver_code` (`deliver_code`)
) COMMENT ='SPU销售SKU绑定（MDM SKU + 电商销售价/履约策略）';

-- 存量库升级（全新环境无需执行）：
-- 1) goods_sku 的历史行不能直接改成本表：本表的 md_sku_id 必须来自 md_sku.id，
--    需先按编码与 MDM 建立映射（code 相同不等于同一身份），人工核对后再灌入：
--    insert into `goods_spu_sku` (spu_id, md_sku_id, md_sku_code, md_sku_name, md_sku_image, price, market_price,
--        priority, status, type, delivery_methods, deliver_code, tenant_id, feature, creator_id, creator, create_time)
--    select s.spu_id, m.id, m.code, m.name, m.image, s.price, s.market_price, s.priority, s.status, s.type,
--           s.delivery_methods, s.deliver_code, s.tenant_id, s.feature, s.creator_id, s.creator, s.create_time
--      from `goods_sku` s join `md_sku` m on m.code = s.code;
-- 2) 属性 / 附件从旧 SKU 维度迁移到绑定维度：
--    update `goods_attr_ref` r join `goods_sku` s on r.ref_id = s.id
--       join `goods_spu_sku` n on n.spu_id = s.spu_id and n.md_sku_code = s.code
--       set r.ref_type = 'SPU_SKU', r.ref_id = n.id where r.ref_type = 'SKU';
--    （附件 goods_attachment 同理；脚本仅作口径示意，执行前按实际 mapping 校对）
-- 3) 购物车 / 订单中的 sku_id 若为旧 goods_sku.id，需按上述映射 UPDATE 成 goods_spu_sku.id 后再删旧表。

-- 商品属性关联值（通用）：属性定义（goods_attr）实际挂到 CATEGORY / SPU / SPU_SKU 上的取值。
-- ref_type 标识挂载对象类型，ref_id 为对象主键（如 spu_id / goods_spu_sku.id）；attr_id 关联属性定义，
-- attr_code/attr_name 冗余便于查询展示；attr_value 存实际值（SELECT/MULTI_SELECT 存选项 code，INPUT 存手工文本）。
-- MULTI_SELECT 一个属性可多行（同一 ref_id + attr_id 多条）。
CREATE TABLE `goods_attr_ref`
(
    `id`         bigint unsigned primary key auto_increment,
    `ref_type`   varchar(16)   not null default '' comment '关联对象类型：CATEGORY / SPU / SPU_SKU',
    `ref_id`     bigint unsigned not null comment '关联对象ID（如 spu_id / goods_spu_sku.id）',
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
) COMMENT ='商品属性关联值（通用：属性定义挂到 CATEGORY/SPU/SPU_SKU 上的实际取值）';

-- 商品附件：上传的图片 / 视频等文件，直接归属某个对象（ref_type=SPU/SPU_SKU/CATEGORY + ref_id）。
-- file_type 区分文件类型（IMAGE 图片 / VIDEO 视频），url 为访问地址；不单独建关联表。
CREATE TABLE `goods_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `name`        varchar(255)  not null default '' comment '附件名称（便于展示/检索）',
    `ref_type`    varchar(16)   not null comment '归属对象类型：SPU / SPU_SKU / CATEGORY',
    `ref_id`      bigint unsigned not null comment '归属对象ID（spu_id / goods_spu_sku.id / category_id）',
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
) COMMENT ='商品附件（图片/视频等，直接归属 SPU/SPU_SKU/CATEGORY）';
