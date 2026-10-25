-- 商品分类（树形）：parentId 指向上级分类（根节点为 null），idPath 记录祖先 id 链（分号包裹、含自身，如 ;1;5;），
-- 子孙范围用 id_path LIKE '%;rootId;%' 一次命中，祖先链用分号拆解；上级变更时后端级联刷新子树 idPath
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
