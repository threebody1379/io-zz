-- 主数据建表脚本（ADR-0002 + ADR-0003 + ADR-0004 + ADR-0005 + ADR-0006 + ADR-0007 + 组织域基线，全新环境初始化用）
-- 该服务尚未发布，脚本即当前全量基线，不含存量库迁移语句
-- 主档：md_brand / md_material / md_sku / md_category / md_attr / md_unit / md_region / md_supplier / md_customer / md_store / md_person / md_org / md_post / md_contract（tenant_id + status 启停）
-- 组织域：md_org_post 为组织-岗位纯关联表（无 tenant_id，靠 org_id / post_id 隔离，物理删除）
--        岗位分类复用通用 md_category（type = POST），岗位实体保持扁平，不建岗位树
-- 人员域：md_person_org / md_person_post 为人员-组织 / 人员-岗位纯关联表（无 tenant_id，靠 person_id 隔离，物理删除），
--        一人可多组织多岗位，随人员 upsert 全量覆盖
-- 品牌：md_brand 为物料 / SKU 共用主档；md_material.brand_id 与 md_sku.brand_id 均可空，
--      品牌被启用的物料或 SKU 引用时禁止禁用，名称在列表/详情按 brand_id 批量回填
-- 条码：md_material_barcode 独立成表并建 tenant_id —— 扫码反查是主数据的主要消费方式，需要索引与库级唯一
-- SKU：md_sku 独立主档（tenant_id + status），material_id 一对多归属物料；计量单位继承物料，不重复维护
--      material_type 冗余自物料（创建时复制、物料改类型时同步），用于免 join 筛选；
--      delivery_methods 由服务端按物料类型生成并校验，deliver_code 仅虚拟物料的 SKU 可填
--      SKU 分类复用 md_category（type = SKU），SKU 属性复用 md_attr（type = SKU），
--      属性值存 md_sku_attr_value（无 tenant_id，靠 sku_id 隔离，随 SKU upsert 全量覆盖）
--      SKU 附件复用 md_attachment（ref_type = SKU、ref_id = sku_id，随 SKU upsert 全量覆盖）
-- 通用子表：md_attachment / md_contact / md_bank / md_address（靠 ref_type + ref_id 隔离，可物理删除）
--      ref_type 当前取值：MATERIAL / SKU / SUPPLIER / CUSTOMER / STORE / CONTRACT
-- 通用分类：md_category（物料 / SKU / 供应商 / 客户 / 店铺 / 岗位分类合一，type = MATERIAL / SKU / SUPPLIER / CUSTOMER / STORE / POST，树形按 type 隔离）
-- 通用属性：md_attr（物料 / SKU 属性，type = MATERIAL / SKU，全局可用不绑定分类）
-- 子表：md_material_attr_value / md_sku_attr_value / md_material_unit_conversion
--      不建 tenant_id，靠父表 ID 隔离，可物理删除
-- 联系人 / 银行账户从表随主表 upsert 全量维护，不建 tenant_id，靠 ref_type + ref_id 间接隔离
-- 历史：md_log（append-only，无 tenant_id，靠 ref_type + ref_id 间接隔离）
--      物料/供应商/客户/合同变更日志合一，summary 为人类可读摘要
--
-- 0/1 语义统一用基类 feature 位维护，不单独建列（对应实体内的 Feature 枚举）：
--   md_material.feature            BATCH_MANAGED = 1<<0 / EXPIRY_MANAGED = 1<<1
--   md_material_barcode.feature    PRIMARY       = 1<<0（主条码）
--   md_attr.feature                REQUIRED      = 1<<0
--   md_contact.feature             PRIMARY       = 1<<0（主联系人，每主档最多一条，服务层保证）
--   md_bank.feature                DEFAULT       = 1<<0（默认账户，每主档最多一条，服务层保证）
--
-- 编码：品牌 / 物料 / SKU / 分类 / 单位 / 属性 / 供应商 / 供应商分类 / 客户 / 客户分类 / 店铺 / 店铺分类 / 岗位分类 / 合同编码在未传时由 infra 发号器生成（SeqnoClient），
--      需先在 infra 库的 seqno_scene 配置以下场景（owner 建议 mdm-server）：
--        MD_BRAND             pattern=MDBRD${seq:6}       reset_type=NONE
--        MD_MATERIAL          pattern=MD${date}${seq:6}   reset_type=DAILY
--        MD_SKU               pattern=MDSKU${seq:6}       reset_type=NONE
--        MD_SKU_CATEGORY      pattern=MDSKUC${seq:6}       reset_type=NONE
--        MD_SKU_ATTR          pattern=MDSKUA${seq:6}       reset_type=NONE
--        MD_MATERIAL_CATEGORY pattern=MDC${seq:6}         reset_type=NONE
--        MD_UNIT              pattern=MDU${seq:6}         reset_type=NONE
--        MD_MATERIAL_ATTR     pattern=MDA${seq:6}         reset_type=NONE
--        MD_SUPPLIER          pattern=MDS${seq:6}         reset_type=NONE
--        MD_SUPPLIER_CATEGORY pattern=MDSC${seq:6}        reset_type=NONE
--        MD_CUSTOMER          pattern=MDCU${seq:6}        reset_type=NONE
--        MD_CUSTOMER_CATEGORY pattern=MDCUC${seq:6}       reset_type=NONE
--        MD_STORE              pattern=MDST${seq:6}        reset_type=NONE
--        MD_STORE_CATEGORY     pattern=MDSTC${seq:6}       reset_type=NONE
--        MD_POST_CATEGORY     pattern=MDP${seq:6}         reset_type=NONE
--        MD_PERSON            pattern=MDPR${seq:6}        reset_type=NONE
--        MD_CONTRACT          pattern=MDCT${seq:6}        reset_type=NONE
--
-- 敏感字段加密（@EncryptField，确定性密文，列宽按约 2 倍预留，只支持 = / IN 等值检索，不纳入 keyword）：
--   md_supplier.tax_no / md_customer.tax_no / md_store.phone / md_contact.phone,email / md_bank.account_no
--   md_person.mobile / md_person.email / md_person.id_no（人员基本信息暂不与 iam 用户打通）

CREATE TABLE `md_brand`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '品牌编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`        varchar(255)  not null default '' comment '品牌名称',
    `remark`      varchar(512)  null default null comment '备注',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`     int unsigned  not null default 0 comment '乐观锁版本号',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_brand_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_brand_tenant_name` (`tenant_id`, `name`)
) COMMENT ='品牌主档（物料与SKU共用，被引用时禁止禁用）';

CREATE TABLE `md_material`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            varchar(64)   not null default '' comment '物料编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`            varchar(255)  not null default '' comment '物料名称',
    `spec`            varchar(255)  not null default '' comment '规格型号',
    `source`          varchar(32)   not null default '' comment '来源编码（如 自产/外购，码表未定）',
    `hazard_level`    varchar(32)   not null default 'NON_HAZARDOUS' comment '危化等级编码（见 Material.HazardLevel 枚举，缺省非危化品）',
    `length`          decimal(20, 6) null comment '长（mm）',
    `width`           decimal(20, 6) null comment '宽（mm）',
    `height`          decimal(20, 6) null comment '高（mm）',
    `volume`          decimal(20, 6) null comment '体积（cm³），独立维护',
    `weight`          decimal(20, 6) null comment '重量（kg），1 个基础计量单位的净重',
    `material_type`   varchar(16)   not null default 'FG' comment '物料类型：RAW 原料 / WIP 半成品 / FG 成品 / PACK 包材 / CONSUMABLE 耗材 / VIRTUAL 虚拟',
    `category_id`     bigint unsigned null default null comment '所属分类ID（md_category.id，type = MATERIAL）',
    `brand_id`        bigint unsigned null default null comment '品牌ID（md_brand.id）',
    `base_unit_code`  varchar(64)   not null default '' comment '基础计量单位编码（md_unit.code）',
    `shelf_life_days` int           null default null comment '保质期（天），NULL 表示不管理',
    `status`          varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`         int unsigned  not null default 0 comment '乐观锁版本号（主表与子表变更都会推进）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_material_tenant_type` (`tenant_id`, `material_type`),
    KEY `idx_md_material_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_md_material_tenant_brand` (`tenant_id`, `brand_id`),
    KEY `idx_md_material_tenant_unit` (`tenant_id`, `base_unit_code`)
) COMMENT ='物料主数据（实物身份与基础属性）';

CREATE TABLE `md_material_barcode`
(
    `id`          bigint unsigned primary key auto_increment,
    `material_id` bigint unsigned not null comment '物料ID（md_material.id）',
    `code`        varchar(64)  not null default '' comment '条码值，租户内跨物料唯一',
    `type`        varchar(16)  not null default 'INTERNAL' comment '条码类型：EAN13 / UPC / INTERNAL / OTHER',
    `unit_code`   varchar(64)  not null default '' comment '该条码对应的计量单位：等于基础单位或已配置换算的辅助单位',

    -- 条码可被独立检索（扫码反查），因此建 tenant_id 并把唯一性放到数据库层；
    -- 从属物料的语义由 material_id 表达，随物料 upsert 全量维护。
    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_barcode_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_material_barcode_material` (`material_id`)
) COMMENT ='物料条码（一物多码，租户内跨物料唯一）';

CREATE TABLE `md_sku`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment 'SKU编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`        varchar(255)  not null default '' comment 'SKU名称（必填）',
    `material_id`      bigint unsigned not null comment '所属物料ID（md_material.id，一个物料可关联多个SKU）',
    `material_type`    varchar(16)     not null default 'FG' comment '物料类型（冗余自 md_material.material_type，创建时复制、物料改类型时同步）',
    `delivery_methods` json            null comment '支持的履约方式：EXPRESS/PICKUP/VERIFY/VIRTUAL，服务端按物料类型生成并校验',
    `deliver_code`     varchar(64)     null default null comment '虚拟交付物业务编码，仅虚拟物料的 SKU 可填',
    `category_id` bigint unsigned null default null comment 'SKU分类ID（md_category.id，type = SKU）',
    `brand_id`    bigint unsigned null default null comment '品牌ID（md_brand.id）',
    `price`       decimal(12, 2) null default null comment '推荐售价（元，静态参考价，非实时成交价）',
    `image`       varchar(512)  null default null comment '主图URL（OSS 等）',
    `spec`        varchar(255)  null default null comment '销售规格，如 黑色/256G',
    `barcode`     varchar(64)   null default null comment 'SKU条码（租户内可空唯一）',
    `remark`      varchar(512)  null default null comment '备注',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`     int unsigned  not null default 0 comment '乐观锁版本号（更新必须携带）',

    -- 可独立检索与管理，因此建 tenant_id；material_id 做一对多归属，不冗余物料字段
    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_sku_tenant_code` (`tenant_id`, `code`),
    UNIQUE KEY `uk_md_sku_tenant_barcode` (`tenant_id`, `barcode`),
    KEY `idx_md_sku_tenant_material` (`tenant_id`, `material_id`),
    KEY `idx_md_sku_tenant_material_type` (`tenant_id`, `material_type`),
    KEY `idx_md_sku_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_md_sku_tenant_brand` (`tenant_id`, `brand_id`),
    KEY `idx_md_sku_tenant_name` (`tenant_id`, `name`)
) COMMENT ='SKU 主数据（一个物料可关联多个SKU）';

CREATE TABLE `md_sku_attr_value`
(
    `id`         bigint unsigned primary key auto_increment,
    `sku_id`     bigint unsigned not null comment 'SKU ID（md_sku.id）',
    `attr_id`    bigint unsigned not null comment '属性定义ID（md_attr.id，type = SKU）',
    `attr_code`  varchar(64)  not null default '' comment '属性编码冗余，便于展示与过滤',
    `attr_name`  varchar(128) not null default '' comment '属性名称冗余，便于展示',
    `attr_value` varchar(2048) not null default '' comment '属性值：SELECT 存选项 value，MULTI_SELECT 存 JSON 数组，NUMBER/DATE 存格式化文本',

    -- 无 tenant_id，靠 sku_id 隔离；随 SKU upsert 全量覆盖，可物理删除
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_sku_attr_value_sku_attr` (`sku_id`, `attr_id`),
    KEY `idx_md_sku_attr_value_attr` (`attr_id`, `attr_value`(64))
) COMMENT ='SKU扩展属性值（一个SKU同一属性一条）';

CREATE TABLE `md_category`
(
    `id`        bigint unsigned primary key auto_increment,
    `code`      varchar(64)     not null default '' comment '分类编码（租户内按 type 唯一，缺省由发号器生成）',
    `name`      varchar(128)    not null default '' comment '分类名称',
    `type`      varchar(16)     not null default 'MATERIAL' comment '分类类型：MATERIAL 物料 / SUPPLIER 供应商 / CUSTOMER 客户 / POST 岗位',
    `parent_id` bigint unsigned null default null comment '上级分类ID（同租户同类型，根节点为 NULL；创建后不可修改）',
    `id_path`   varchar(512)    not null default '' comment '祖先id链（分号包裹、含自身），如 ;1;5;；由服务层维护',
    `priority`  int             not null default 0 comment '显示顺序（升序）',
    `status`    varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_category_tenant_type_code` (`tenant_id`, `type`, `code`),
    KEY `idx_md_category_tenant_type_parent` (`tenant_id`, `type`, `parent_id`),
    KEY `idx_md_category_tenant_type_path` (`tenant_id`, `type`, `id_path`),
    KEY `idx_md_category_tenant_type_status` (`tenant_id`, `type`, `status`)
) COMMENT ='MDM 通用分类（物料/供应商合一，树形，按 type 隔离）';

CREATE TABLE `md_unit`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           varchar(64)     not null default '' comment '单位编码（租户内唯一，如 PCS/BOX/KG/M，缺省由发号器生成）',
    `name`           varchar(64)     not null default '' comment '单位名称（如 个/箱/千克/米）',
    `symbol`         varchar(16)     not null default '' comment '单位符号（如 kg、m）',
    `dimension`      varchar(16)     not null default 'COUNT' comment '量纲：COUNT / WEIGHT / LENGTH / VOLUME',
    `decimal_places` tinyint unsigned not null default 0 comment '数量小数位（0 表示整数）',
    `status`         varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_unit_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_unit_tenant_dimension` (`tenant_id`, `dimension`)
) COMMENT ='计量单位（换算只在物料维度维护）';

-- 行政区划（ADR-0005：从 infra.region 迁入，按租户隔离）
-- 每个租户一份省/市/区县基础数据（标准行政区划代码由导入脚本写入），镇/街道可由租户自行添加；
-- code 为租户内业务身份（uk(tenant_id, code)），创建后不可变；id 为库内自增代理键，不再等于行政区划代码。
-- 无领域事件：层级与启停状态由管理端显式维护，不做上下级级联。
CREATE TABLE `md_region`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)     not null default '' comment '行政区划编码（租户内唯一；标准区划沿用国家标准代码，租户自定义镇自行编码，创建后不可变）',
    `name`        varchar(128)    not null default '' comment '行政区划名称',
    `parent_id`   bigint unsigned not null default 0 comment '父级ID（同一租户内的父节点 id；0 表示根节点）',
    `level`       smallint        not null default 0 comment '层级：0国家 / 1省 / 2市 / 3县 / 4乡镇',
    `lng`         decimal(10, 7)  null comment '经度（东经正、西经负，范围[-180,180]）',
    `lat`         decimal(10, 7)  null comment '纬度（北纬正、南纬负，范围[-90,90]）',
    `geo_hash`    varchar(16)     not null default '' comment 'geohash 编码（由 lng/lat 自动计算）',
    `status`      varchar(16)     not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json            null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint          not null comment '创建者id',
    `creator`     varchar(64)     not null comment '创建者',
    `create_time` datetime(3)     not null default current_timestamp(3),
    `modifier_id` bigint          null comment '更新者id',
    `modifier`    varchar(64)     null comment '更新者',
    `modify_time` datetime(3)     not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_region_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_region_tenant_parent` (`tenant_id`, `parent_id`),
    KEY `idx_md_region_tenant_level` (`tenant_id`, `level`),
    KEY `idx_md_region_tenant_name` (`tenant_id`, `name`)
) COMMENT ='行政区划（按租户隔离，租户可自行扩展镇/街道）';

CREATE TABLE `md_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `ref_type`    varchar(16)   not null comment '归属对象类型：MATERIAL 物料 / SUPPLIER 供应商',
    `ref_id`      bigint unsigned not null comment '归属对象ID（material_id / supplier_id）',
    `name`        varchar(255) not null default '' comment '附件名称',
    `file_type`   varchar(16)  not null default 'IMAGE' comment '文件类型：IMAGE / VIDEO / DOC / OTHER',
    `url`         varchar(512) not null default '' comment '访问地址（OSS 等）',
    `priority`    int          not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_attachment_ref` (`ref_type`, `ref_id`)
) COMMENT ='MDM 通用附件（物料/SKU/供应商共用，靠 ref_type + ref_id 隔离，可物理删除）';

CREATE TABLE `md_attr`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '属性编码（租户内唯一，缺省由发号器生成）',
    `name`        varchar(128) not null default '' comment '属性名称',
    `type`        varchar(16)  not null default 'MATERIAL' comment '属性域：MATERIAL 物料属性',
    `value_type`  varchar(24)  not null default 'INPUT' comment '录入方式：INPUT / SELECT / MULTI_SELECT / NUMBER / DATE',
    `options`     json         null comment 'SELECT/MULTI_SELECT 选项，JSON 数组，每项含 value/label',
    `priority`    int          not null default 0 comment '显示顺序（升序）',
    `status`      varchar(16)  not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_attr_tenant_type_code` (`tenant_id`, `type`, `code`),
    KEY `idx_md_attr_tenant_type_value_type` (`tenant_id`, `type`, `value_type`)
) COMMENT ='MDM 通用扩展属性（物料/供应商合一，按 type 隔离，全局可用不绑定分类）';

CREATE TABLE `md_material_attr_value`
(
    `id`          bigint unsigned primary key auto_increment,
    `material_id` bigint unsigned not null comment '物料ID',
    `attr_id`     bigint unsigned not null comment '属性定义ID（md_attr.id，type = MATERIAL）',
    `attr_code`   varchar(64)  not null default '' comment '属性编码（冗余，便于展示/过滤）',
    `attr_name`   varchar(128) not null default '' comment '属性名称（冗余）',
    `attr_value`  varchar(2048) not null default '' comment '属性值（业务原文）：SELECT 存选项 value；MULTI_SELECT 存 JSON 数组；NUMBER/DATE 存格式化文本',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_attr_value_material_attr` (`material_id`, `attr_id`),
    KEY `idx_md_material_attr_value_attr` (`attr_id`, `attr_value`(64))
) COMMENT ='物料扩展属性值（一个物料同一属性一条）';

CREATE TABLE `md_material_unit_conversion`
(
    `id`             bigint unsigned primary key auto_increment,
    `material_id`    bigint unsigned not null comment '物料ID',
    `from_unit_code` varchar(64)     not null default '' comment '辅助单位编码（md_unit.code），目标单位恒为物料基础单位',
    `factor`         decimal(28, 12) not null comment '换算系数：1 from_unit = factor 基础单位（服务层校验 > 0）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_unit_conversion_material_unit` (`material_id`, `from_unit_code`)
) COMMENT ='物料单位换算（辅助单位 → 基础单位，单向）';

-- 分类不再绑定属性：属性定义全局可用，原分类属性绑定表已移除

CREATE TABLE `md_log`
(
    `id`             bigint unsigned primary key auto_increment,
    `ref_type`       varchar(16)   not null comment '归属对象类型：MATERIAL 物料 / SUPPLIER 供应商',
    `ref_id`         bigint unsigned not null comment '归属对象ID（material_id / supplier_id）',
    `action`         varchar(16)  not null comment '变更类型：CREATE / UPDATE',
    `summary`        varchar(2048) not null default '' comment '变更摘要（人类可读，敏感字段已掩码）',
    `old_value`      json         null comment '变更前快照（敏感字段已掩码，创建时为空）',
    `new_value`      json         null comment '变更后快照（敏感字段已掩码）',

    -- append-only 日志表：不建 tenant_id，靠 ref_type + ref_id 间接隔离，查询接口必须经主表校验归属
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '操作者id',
    `creator`     varchar(64)    not null comment '操作者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_md_log_ref` (`ref_type`, `ref_id`, `id`)
) COMMENT ='MDM 通用变更日志（物料/供应商合一，append-only，靠 ref_type + ref_id 隔离）';

-- 供应商（ADR-0006）：主表 + 分类字典 + 通用从表聚合，不复用 ECS tms_supplier 物流承运商档案。
-- 主表与分类字典按 tenant_id 隔离、status 启停、不物理删除；联系人 / 银行账户 / 附件 / 日志不建 tenant_id，靠 ref_type + ref_id 间接隔离。
-- 主表 code / tax_no 租户内唯一（tax_no 加密存储，空串由服务层规范化为 NULL 后再落库，唯一键只约束非空值）；
-- version 为聚合乐观锁：主表及联系人 / 银行账户 / 地址 / 附件变更都会推进，更新须回传列表/详情拿到的值。
-- 联系人 / 银行账户 / 地址 / 附件随主表 upsert 全量维护：null 不改、空列表清空；主联系人 / 默认账户 / 默认地址由 feature 位表达，服务层保证唯一。
-- 变更日志 append-only，仅在发生实际变更时追加，快照中 taxNo / 联系人 phone,email / 银行账户 accountNo / 地址 contactPhone 已按 MaskType 掩码。

CREATE TABLE `md_supplier`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment '供应商编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(255)  not null default '' comment '供应商全称',
    `short_name`    varchar(128)  not null default '' comment '供应商简称',
    `supplier_type` varchar(16)   not null default 'OTHER' comment '供应商类型：GOODS 物料 / SERVICE 服务 / LOGISTICS 物流 / OTHER 其他',
    `category_id`   bigint unsigned null default null comment '供应商分类ID（md_category.id，type = SUPPLIER）',
    `tax_no`        varchar(128)  null default null comment '统一社会信用代码/税号（加密存储，租户内非空唯一；密文预留长度）',
    `address`       varchar(512)  not null default '' comment '经营/联系地址（纯文本，不关联 md_region）',
    `remark`        varchar(512)  not null default '' comment '备注',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`       int unsigned  not null default 0 comment '聚合乐观锁版本号（主表与子表变更都会推进）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_supplier_tenant_code` (`tenant_id`, `code`),
    UNIQUE KEY `uk_md_supplier_tenant_tax_no` (`tenant_id`, `tax_no`),
    KEY `idx_md_supplier_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_md_supplier_tenant_type` (`tenant_id`, `supplier_type`),
    KEY `idx_md_supplier_tenant_name` (`tenant_id`, `name`)
) COMMENT ='供应商主数据（租户内统一身份）';

CREATE TABLE `md_contact`
(
    `id`          bigint unsigned primary key auto_increment,
    `ref_type`    varchar(16)   not null comment '归属对象类型：当前仅 SUPPLIER 供应商',
    `ref_id`      bigint unsigned not null comment '归属对象ID（当前为 supplier_id）',
    `name`        varchar(64)   not null default '' comment '联系人姓名',
    `department`  varchar(64)   not null default '' comment '所属部门',
    `phone`       varchar(128)  not null default '' comment '联系电话（加密存储，密文预留长度）',
    `email`       varchar(256)  not null default '' comment '联系邮箱（加密存储，密文预留长度）',
    `priority`    int           not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识：PRIMARY = 1<<0（主联系人，每主档最多一条，服务层保证）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_contact_ref` (`ref_type`, `ref_id`)
) COMMENT ='MDM 通用联系人（当前仅供应商使用，靠 ref_type + ref_id 隔离，随主表全量维护）';

CREATE TABLE `md_bank`
(
    `id`           bigint unsigned primary key auto_increment,
    `ref_type`     varchar(16)   not null comment '归属对象类型：当前仅 SUPPLIER 供应商',
    `ref_id`       bigint unsigned not null comment '归属对象ID（当前为 supplier_id）',
    `bank_name`    varchar(128)  not null default '' comment '开户银行',
    `bank_branch`  varchar(128)  not null default '' comment '开户支行',
    `account_name` varchar(128)  not null default '' comment '账户名称',
    `account_no`   varchar(128)  not null default '' comment '银行账号（加密存储，密文预留长度）',
    `account_type` varchar(16)   not null default 'PUBLIC' comment '账户类型：PUBLIC 对公 / PRIVATE 私人',
    `priority`     int           not null default 0 comment '显示顺序（升序）',

    `feature`      bigint unsigned not null default 0 comment '特性标识：DEFAULT = 1<<0（默认账户，每主档最多一条，服务层保证）',
    `ext`          json           null comment '额外信息，使用 json 便于查询',
    `creator_id`   bigint         not null comment '创建者id',
    `creator`      varchar(64)    not null comment '创建者',
    `create_time`  datetime(3)    not null default current_timestamp(3),
    `modifier_id`  bigint         null comment '更新者id',
    `modifier`     varchar(64)    null comment '更新者',
    `modify_time`  datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_bank_ref` (`ref_type`, `ref_id`)
) COMMENT ='MDM 通用银行账户（当前仅供应商使用，靠 ref_type + ref_id 隔离，随主表全量维护）';

CREATE TABLE `md_address`
(
    `id`             bigint unsigned primary key auto_increment,
    `ref_type`       varchar(16)   not null comment '归属对象类型：当前仅 SUPPLIER 供应商',
    `ref_id`         bigint unsigned not null comment '归属对象ID（当前为 supplier_id）',
    `contact_name`   varchar(64)   not null default '' comment '联系人',
    `contact_phone`  varchar(128)  not null default '' comment '联系电话（加密存储，密文预留长度）',
    `province`       varchar(64)   not null default '' comment '省',
    `province_code`  varchar(64)   not null default '' comment '省编码（region.code）',
    `city`           varchar(64)   not null default '' comment '市',
    `city_code`      varchar(64)   not null default '' comment '市编码（region.code）',
    `district`       varchar(64)   not null default '' comment '区/县',
    `district_code`  varchar(64)   not null default '' comment '区/县编码（region.code）',
    `town`           varchar(64)   not null default '' comment '镇/乡/街道（选填）',
    `town_code`      varchar(64)   not null default '' comment '镇编码（region.code，选填）',
    `detail`         varchar(256)  not null default '' comment '详细地址',
    `priority`       int           not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识：DEFAULT = 1<<0（默认地址，每主档最多一条，服务层保证）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_address_ref` (`ref_type`, `ref_id`)
) COMMENT ='MDM 通用地址（当前仅供应商使用，字段参照 MemberAddress；靠 ref_type + ref_id 隔离，随主表全量维护）';

-- 供应商分类字典已并入 md_category（type = SUPPLIER），DDL 不再在此重复

-- 客户（ADR-0007）：主表 + 通用从表聚合，不复用 ECS 会员 / 商户档案。
-- 主表按 tenant_id 隔离、status 启停、不物理删除；联系人 / 银行账户 / 地址 / 附件 / 日志不建 tenant_id，靠 ref_type = CUSTOMER + ref_id 间接隔离。
-- 主表 code 租户内唯一（创建后不可变）；tax_no 可空唯一（空串由服务层规范化为 NULL 后落库，唯一键只约束非空值）且加密存储。
-- version 为聚合乐观锁：主表及通用从表变更都会推进，更新须回传列表/详情拿到的值。
-- 联系人 / 银行账户 / 地址 / 附件随主表 upsert 全量维护：null 不改、空列表清空（后续 service 层实现）。
-- 分类字典复用 md_category（type = CUSTOMER），不单独建表；变更日志复用 md_log（ref_type = CUSTOMER），快照敏感字段须掩码。
CREATE TABLE `md_customer`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment '客户编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(255)  not null default '' comment '客户全称',
    `short_name`    varchar(128)  not null default '' comment '客户简称',
    `customer_type` varchar(16)   not null default 'ENTERPRISE' comment '客户类型：ENTERPRISE 企业 / INDIVIDUAL 个人 / GOVERNMENT 政府 / OTHER 其他',
    `category_id`   bigint unsigned null default null comment '客户分类ID（md_category.id，type = CUSTOMER）',
    `tax_no`        varchar(128)  null default null comment '统一社会信用代码/税号（加密存储，租户内可空唯一；密文预留长度）',
    `address`       varchar(512)  not null default '' comment '经营/联系地址（纯文本，不关联 md_region）',
    `remark`        varchar(512)  not null default '' comment '备注',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`       int unsigned  not null default 0 comment '聚合乐观锁版本号（主表与通用从表变更都会推进）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_customer_tenant_code` (`tenant_id`, `code`),
    UNIQUE KEY `uk_md_customer_tenant_tax_no` (`tenant_id`, `tax_no`),
    KEY `idx_md_customer_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_md_customer_tenant_type` (`tenant_id`, `customer_type`),
    KEY `idx_md_customer_tenant_name` (`tenant_id`, `name`)
) COMMENT ='客户主数据（租户内统一身份）';

-- 客户分类字典已并入 md_category（type = CUSTOMER），DDL 不再在此重复

-- 店铺主数据：主表 + 通用从表聚合；ECS 门店已下线，store_id 即 md_store.id（线下门店 storeType=OFFLINE）。
-- 主表按 tenant_id 隔离、status 启停、不物理删除；联系人 / 地址 / 附件 / 日志不建 tenant_id，靠 ref_type = STORE + ref_id 间接隔离。
-- 主表 code 租户内唯一（创建后不可变）；phone 可空且加密存储（空串由服务层规范化为 NULL 后落库）。
-- config 为类型化参数 JSON：OFFLINE = 收银终端号 + 省市区；ONLINE = 平台类型；VIRTUAL 可为空，按 store_type 校验。
-- version 为聚合乐观锁：主表及通用从表变更都会推进，更新须回传列表/详情拿到的值。
-- 联系人 / 地址 / 附件随主表 upsert 全量维护：null 不改、空列表清空；主联系人 / 默认地址由 feature 位表达，服务层保证唯一。
-- 分类字典复用 md_category（type = STORE），不单独建表；变更日志复用 md_log（ref_type = STORE），快照敏感字段须掩码。
CREATE TABLE `md_store`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment '店铺编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(255)  not null default '' comment '店铺名称',
    `short_name`    varchar(128)  null default null comment '店铺简称',
    `store_type`     varchar(16)   not null default 'OFFLINE' comment '店铺类型：ONLINE 线上 / OFFLINE 线下 / VIRTUAL 虚拟',
    `category_id`   bigint unsigned null default null comment '店铺分类ID（md_category.id，type = STORE）',
    `phone`         varchar(128)  null default null comment '联系电话（加密存储，密文预留长度；只支持等值检索）',
    `address`       varchar(512)  null default null comment '店铺地址（纯文本，结构化地址在 md_address 维护）',
    `remark`        varchar(512)  null default null comment '备注',
    `config`        json          null comment '类型化参数（OFFLINE 终端号/省市区，ONLINE 平台类型，VIRTUAL 可空）',
    `status`        varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`       int unsigned  not null default 0 comment '聚合乐观锁版本号（主表与子表变更都会推进）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_store_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_store_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_md_store_tenant_type` (`tenant_id`, `store_type`),
    KEY `idx_md_store_tenant_name` (`tenant_id`, `name`),
    KEY `idx_md_store_tenant_phone` (`tenant_id`, `phone`)
) COMMENT ='店铺主数据（租户内统一身份，不复用 ECS 履约门店）';

-- 店铺分类字典已并入 md_category（type = STORE），DDL 不再在此重复

-- 组织架构域（全局唯一组织主档：iam 已下线 iam_org，账号 / 数据权限 / 业务 org_id 统一使用 md_org.id）。
-- md_org / md_post 按 tenant_id 隔离、status 启停、不物理删除；code 租户内唯一且创建后不可变，由调用方显式传入。
-- md_org.id_path 为分号包裹、含自身的祖先链（如 ;1;2;），由服务层维护。
-- md_org.org_type 区分 COMPANY 公司 / DEPARTMENT 部门，未指定默认 DEPARTMENT。
-- 岗位分类复用 md_category（type = POST），md_post.category_id 关联，岗位本身不建树。
CREATE TABLE `md_org`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '组织编码（租户内唯一，创建后不可变）',
    `name`        varchar(128)  not null default '' comment '组织名称',
    `org_type`    varchar(16)   not null default 'DEPARTMENT' comment '组织类型：COMPANY 公司 / DEPARTMENT 部门',
    `parent_id`   bigint unsigned null default null comment '上级组织ID（md_org.id，根节点为 NULL）',
    `id_path`     varchar(512)  not null default '' comment '祖先id链（分号包裹、含自身），如 ;1;2;；由服务层维护',
    `priority`    int           not null default 0 comment '显示顺序（升序）',
    `mobile`      varchar(64)   not null default '' comment '联系电话',
    `email`       varchar(128)  not null default '' comment '邮箱',
    `address`     varchar(512)  not null default '' comment '地址（纯文本，不关联 md_region）',
    `leader_id`   bigint unsigned null default null comment '组织主管用户ID（仅存ID，不在本域装配用户信息）',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_org_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_org_tenant_type` (`tenant_id`, `org_type`),
    KEY `idx_md_org_tenant_parent` (`tenant_id`, `parent_id`),
    KEY `idx_md_org_tenant_path` (`tenant_id`, `id_path`),
    KEY `idx_md_org_tenant_name` (`tenant_id`, `name`)
) COMMENT ='组织主数据（全局组织身份；iam 账号 / 数据权限 / 业务 org_id 统一引用本表 ID）';

CREATE TABLE `md_post`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '岗位编码（租户内唯一，创建后不可变）',
    `name`        varchar(128)  not null default '' comment '岗位名称',
    `category_id` bigint unsigned null default null comment '岗位分类ID（md_category.id，type = POST）',
    `priority`    int           not null default 0 comment '显示顺序（升序）',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_post_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_post_tenant_category` (`tenant_id`, `category_id`),
    KEY `idx_md_post_tenant_name` (`tenant_id`, `name`)
) COMMENT ='岗位主数据（租户内统一岗位身份；与 iam.org.Post 暂时独立）';

CREATE TABLE `md_org_post`
(
    `id`          bigint unsigned primary key auto_increment,
    `org_id`      bigint unsigned not null comment '组织ID（md_org.id）',
    `post_id`     bigint unsigned not null comment '岗位ID（md_post.id）',
    `priority`    int             not null default 0 comment '显示顺序（升序）',

    -- 纯关联表：不建 tenant_id，靠 org_id / post_id 间接隔离，物理删除、不设 status
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_org_post_org_post` (`org_id`, `post_id`),
    KEY `idx_md_org_post_post` (`post_id`)
) COMMENT ='组织-岗位关联（纯关联表，不建 tenant_id，靠 org_id / post_id 隔离）';

-- 人员主数据：统一维护人员基本信息（姓名/性别/头像/证件等）；变更发 mdm-person-upserted 事件。
-- 账号只存 person_id 关联 iam_account，不存 account_id、不建登录账号；登录时 iam 通过 PersonApi 取人员及组织岗位。
-- 一人可多组织 / 多岗位，关联走 md_person_org / md_person_post 纯关联表（无 tenant_id，靠 person_id 间接隔离）。
CREATE TABLE `md_person`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)   not null default '' comment '人员编码/工号（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`        varchar(128)  not null default '' comment '人员姓名',
    `gender`      varchar(16)   not null default 'OTHER' comment '性别：MALE 男 / FEMALE 女 / OTHER 其他',
    `birthday`    date          null default null comment '出生日期',
    `mobile`      varchar(128)  null default null comment '手机号（加密存储，密文预留长度）',
    `email`       varchar(128)  null default null comment '邮箱（加密存储，密文预留长度）',
    `id_type`     varchar(16)   not null default 'ID_CARD' comment '证件类型：ID_CARD 身份证 / PASSPORT 护照 / OTHER 其他',
    `id_no`       varchar(128)  null default null comment '证件号码（加密存储，密文预留长度）',
    `remark`      varchar(512)  null default null comment '备注',
    `status`      varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_person_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_person_tenant_name` (`tenant_id`, `name`),
    KEY `idx_md_person_tenant_gender` (`tenant_id`, `gender`)
) COMMENT ='人员主数据（租户内统一身份，iam_account.person_id 关联本表 id）';

-- 人员-组织关联：一人可属多组织，一组织可有多人；随人员 upsert 全量覆盖
CREATE TABLE `md_person_org`
(
    `id`          bigint unsigned primary key auto_increment,
    `person_id`   bigint unsigned not null comment '人员ID（md_person.id）',
    `org_id`      bigint unsigned not null comment '组织ID（md_org.id）',
    `priority`    int             not null default 0 comment '显示顺序（升序）',

    -- 纯关联表：不建 tenant_id，靠 person_id 间接隔离，物理删除、不设 status
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_person_org_person_org` (`person_id`, `org_id`),
    KEY `idx_md_person_org_org` (`org_id`)
) COMMENT ='人员-组织关联（纯关联表，不建 tenant_id，靠 person_id 隔离）';

-- 人员-岗位关联：一人可任多岗位，一岗位可有多人；随人员 upsert 全量覆盖
CREATE TABLE `md_person_post`
(
    `id`          bigint unsigned primary key auto_increment,
    `person_id`   bigint unsigned not null comment '人员ID（md_person.id）',
    `post_id`     bigint unsigned not null comment '岗位ID（md_post.id）',
    `priority`    int             not null default 0 comment '显示顺序（升序）',

    -- 纯关联表：不建 tenant_id，靠 person_id 间接隔离，物理删除、不设 status
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_person_post_person_post` (`person_id`, `post_id`),
    KEY `idx_md_person_post_post` (`post_id`)
) COMMENT ='人员-岗位关联（纯关联表，不建 tenant_id，靠 person_id 隔离）';

-- 合同主数据（ADR-0011）：甲方为 md_org 中 org_type = COMPANY 的启用组织；乙方由 party_b_type 区分，引用启用的供应商或客户主档。
-- 主表按 tenant_id 隔离、status 启停、不物理删除；甲乙双方创建后不可修改，code 租户内唯一且创建后不可变。
-- 附件 / 变更日志复用 foundation 通用表（ref_type = CONTRACT）：附件随 upsert 全量覆盖（null 不改、空列表清空）；version 为聚合乐观锁。
CREATE TABLE `md_contract`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           varchar(64)    not null default '' comment '合同编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`           varchar(255)   not null default '' comment '合同名称',
    `contract_type`   varchar(16)    not null default 'OTHER' comment '合同类型：PURCHASE 采购 / SALE 销售 / SERVICE 服务 / OTHER 其他',
    `contract_nature` varchar(16)    not null default 'MASTER' comment '合同性质：MASTER 主合同 / SUPPLEMENT 补充协议 / FRAMEWORK 框架协议 / OTHER 其他',
    `origin_pdf_url`  varchar(512)   null default null comment '原始PDF访问地址（签署原件扫描件）',
    `party_a_org_id` bigint unsigned not null comment '甲方组织ID（md_org.id，org_type = COMPANY）',
    `party_b_type`   varchar(16)    not null comment '乙方类型：SUPPLIER 供应商 / CUSTOMER 客户',
    `party_b_id`     bigint unsigned not null comment '乙方ID（SUPPLIER 时 md_supplier.id，CUSTOMER 时 md_customer.id）',
    `sign_date`      date           null default null comment '签订日期',
    `start_date`     date           null default null comment '生效日期',
    `end_date`       date           null default null comment '到期日期（不早于生效日期）',
    `amount`         decimal(18,2)  null default null comment '合同金额',
    `remark`         varchar(512)   null default null comment '备注',
    `status`         varchar(16)    not null default 'ENABLE' comment '状态：ENABLE / DISABLE',
    `version`        int unsigned   not null default 0 comment '聚合乐观锁版本号（主表与附件变更都会推进）',

    `tenant_id`   bigint          not null default 0 comment '租户',
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性（首期无已登记位）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_contract_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_contract_tenant_party_a` (`tenant_id`, `party_a_org_id`),
    KEY `idx_md_contract_tenant_party_b` (`tenant_id`, `party_b_type`, `party_b_id`),
    KEY `idx_md_contract_tenant_type_nature` (`tenant_id`, `contract_type`, `contract_nature`),
    KEY `idx_md_contract_tenant_name` (`tenant_id`, `name`),
    KEY `idx_md_contract_tenant_status` (`tenant_id`, `status`)
) COMMENT ='合同主数据（甲方为公司组织，乙方为供应商或客户）';

