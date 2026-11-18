-- 主数据建表脚本（ADR-0002 + ADR-0003 + ADR-0004 + ADR-0005 + ADR-0006 基线，全新环境初始化用）
-- 该服务尚未发布，脚本即当前全量基线，不含存量库迁移语句
-- 主档：md_material / md_material_category / md_unit / md_material_attr / md_region / md_supplier / md_supplier_category（tenant_id + status 启停）
-- 条码：md_material_barcode 独立成表并建 tenant_id —— 扫码反查是主数据的主要消费方式，需要索引与库级唯一
-- 子表：md_material_attachment / md_material_attr_value / md_material_unit_conversion / md_material_category_attr
--      不建 tenant_id，靠父表 ID 隔离，可物理删除
-- 供应商从表：md_supplier_contact / md_supplier_bank / md_supplier_attachment
--      不建 tenant_id，靠 supplier_id 隔离，随主表 upsert 全量维护，可物理删除
-- 历史：md_material_log / md_supplier_log（append-only，无 tenant_id，靠主表 ID 间接隔离）
--
-- 0/1 语义统一用基类 feature 位维护，不单独建列（对应实体内的 Feature 枚举）：
--   md_material.feature            BATCH_MANAGED = 1<<0 / EXPIRY_MANAGED = 1<<1
--   md_material_barcode.feature    PRIMARY       = 1<<0（主条码）
--   md_material_attr.feature       REQUIRED      = 1<<0
--   md_supplier_contact.feature    PRIMARY       = 1<<0（主联系人，每供应商最多一条，服务层保证）
--   md_supplier_bank.feature       DEFAULT       = 1<<0（默认账户，每供应商最多一条，服务层保证）
-- 例外：md_material_category_attr.is_required 是三态（NULL 继承 / 0 / 1），保留为列
--
-- 编码：物料 / 分类 / 单位 / 属性 / 供应商 / 供应商分类编码在未传时由 infra 发号器生成（SeqnoClient），
--      需先在 infra 库的 seqno_scene 配置以下场景（owner 建议 mdm-server）：
--        MD_MATERIAL          pattern=MD${date}${seq:6}   reset_type=DAILY
--        MD_MATERIAL_CATEGORY pattern=MDC${seq:6}         reset_type=NONE
--        MD_UNIT              pattern=MDU${seq:6}         reset_type=NONE
--        MD_MATERIAL_ATTR     pattern=MDA${seq:6}         reset_type=NONE
--        MD_SUPPLIER          pattern=MDS${seq:6}         reset_type=NONE
--        MD_SUPPLIER_CATEGORY pattern=MDSC${seq:6}        reset_type=NONE
--
-- 敏感字段加密（@EncryptField，确定性密文，列宽按约 2 倍预留，只支持 = / IN 等值检索，不纳入 keyword）：
--   md_supplier.tax_no / md_supplier_contact.phone,email / md_supplier_bank.account_no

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
    `material_type`   varchar(16)   not null default 'FG' comment '物料类型：RAW 原料 / WIP 半成品 / FG 成品 / PACK 包材 / CONSUMABLE 耗材',
    `category_id`     bigint unsigned null default null comment '所属分类ID（md_material_category.id）',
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

CREATE TABLE `md_material_category`
(
    `id`        bigint unsigned primary key auto_increment,
    `code`      varchar(64)     not null default '' comment '分类编码（租户内唯一，缺省由发号器生成）',
    `name`      varchar(128)    not null default '' comment '分类名称',
    `parent_id` bigint unsigned null default null comment '上级分类ID，根节点为 NULL；创建后不可修改',
    `id_path`   varchar(512)    not null default '' comment '祖先id链（分号包裹、含自身），如 ;1;5;',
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
    UNIQUE KEY `uk_md_material_category_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_material_category_tenant_parent` (`tenant_id`, `parent_id`),
    KEY `idx_md_material_category_tenant_path` (`tenant_id`, `id_path`),
    KEY `idx_md_material_category_tenant_status` (`tenant_id`, `status`)
) COMMENT ='物料分类（树形）';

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

CREATE TABLE `md_material_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `material_id` bigint unsigned not null comment '物料ID',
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
    KEY `idx_md_material_attachment_material` (`material_id`)
) COMMENT ='物料附件（从属物料，可物理删除）';

CREATE TABLE `md_material_attr`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '属性编码（租户内唯一，缺省由发号器生成）',
    `name`        varchar(128) not null default '' comment '属性名称',
    `type`        varchar(16)  not null default 'INPUT' comment '录入方式：INPUT / SELECT / MULTI_SELECT / NUMBER / DATE',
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
    UNIQUE KEY `uk_md_material_attr_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_material_attr_tenant_type` (`tenant_id`, `type`)
) COMMENT ='物料扩展属性定义（适用范围由 md_material_category_attr 决定）';

CREATE TABLE `md_material_attr_value`
(
    `id`          bigint unsigned primary key auto_increment,
    `material_id` bigint unsigned not null comment '物料ID',
    `attr_id`     bigint unsigned not null comment '属性定义ID（md_material_attr.id）',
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

CREATE TABLE `md_material_category_attr`
(
    `id`          bigint unsigned primary key auto_increment,
    `category_id` bigint unsigned not null comment '分类ID（md_material_category.id）',
    `attr_id`     bigint unsigned not null comment '属性定义ID（md_material_attr.id）',
    -- 三态（NULL 继承 / 0 非必填 / 1 必填），无法用单个 feature 位表达，保留为列
    `is_required` tinyint        null default null comment 'NULL 继承属性定义的必填设置；0 / 1 覆盖',
    `priority`    int            not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_category_attr_cat_attr` (`category_id`, `attr_id`),
    KEY `idx_md_material_category_attr_attr` (`attr_id`)
) COMMENT ='分类-属性绑定（未绑定分类的属性全局可用；绑定后在该分类及子树生效）';

CREATE TABLE `md_material_log`
(
    `id`             bigint unsigned primary key auto_increment,
    `material_id`    bigint unsigned not null comment '物料ID',
    `action`         varchar(16)  not null default 'UPDATE' comment '变更类型：CREATE / UPDATE',
    `changed_fields` json         null comment '发生变化的字段名数组（含 barcodes/attrValues 等子表键）',
    `old_value`      json         null comment '变更前快照（创建时为空）',
    `new_value`      json         null comment '变更后快照',

    -- append-only 日志表：不建 tenant_id，靠 material_id 间接隔离，查询接口必须经主表校验归属
    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_md_material_log_material` (`material_id`)
) COMMENT ='物料主档变更历史（append-only）';

-- 供应商（ADR-0006）：六表聚合，不复用 ECS tms_supplier 物流承运商档案。
-- 主表与分类字典按 tenant_id 隔离、status 启停、不物理删除；三张从表与日志表不建 tenant_id，靠 supplier_id 间接隔离。
-- 主表 code / tax_no 租户内唯一（tax_no 加密存储，空串由服务层规范化为 NULL 后再落库，唯一键只约束非空值）；
-- version 为聚合乐观锁：主表及联系人 / 银行账户 / 附件变更都会推进，更新须回传列表/详情拿到的值。
-- 联系人 / 银行账户 / 附件随主表 upsert 全量维护：null 不改、空列表清空；主联系人 / 默认账户由 feature 位表达，服务层保证唯一。
-- 变更日志 append-only，仅在发生实际变更时追加，快照中 taxNo / 联系人 phone,email / 银行账户 accountNo 已按 MaskType 掩码。

CREATE TABLE `md_supplier`
(
    `id`            bigint unsigned primary key auto_increment,
    `code`          varchar(64)   not null default '' comment '供应商编码（租户内唯一，创建后不可变，缺省由发号器生成）',
    `name`          varchar(255)  not null default '' comment '供应商全称',
    `short_name`    varchar(128)  not null default '' comment '供应商简称',
    `supplier_type` varchar(16)   not null default 'OTHER' comment '供应商类型：GOODS 物料 / SERVICE 服务 / LOGISTICS 物流 / OTHER 其他',
    `category_id`   bigint unsigned null default null comment '供应商分类ID（md_supplier_category.id）',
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

CREATE TABLE `md_supplier_contact`
(
    `id`          bigint unsigned primary key auto_increment,
    `supplier_id` bigint unsigned not null comment '供应商ID（md_supplier.id）',
    `name`        varchar(64)   not null default '' comment '联系人姓名',
    `department`  varchar(64)   not null default '' comment '所属部门',
    `phone`       varchar(128)  not null default '' comment '联系电话（加密存储，密文预留长度）',
    `email`       varchar(256)  not null default '' comment '联系邮箱（加密存储，密文预留长度）',
    `priority`    int           not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识：PRIMARY = 1<<0（主联系人，每供应商最多一条，服务层保证）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_supplier_contact_supplier` (`supplier_id`)
) COMMENT ='供应商联系人（从属供应商，随主表全量维护）';

CREATE TABLE `md_supplier_bank`
(
    `id`           bigint unsigned primary key auto_increment,
    `supplier_id`  bigint unsigned not null comment '供应商ID（md_supplier.id）',
    `bank_name`    varchar(128)  not null default '' comment '开户银行',
    `bank_branch`  varchar(128)  not null default '' comment '开户支行',
    `account_name` varchar(128)  not null default '' comment '账户名称',
    `account_no`   varchar(128)  not null default '' comment '银行账号（加密存储，密文预留长度）',
    `account_type` varchar(16)   not null default 'PUBLIC' comment '账户类型：PUBLIC 对公 / PRIVATE 私人',
    `priority`     int           not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识：DEFAULT = 1<<0（默认账户，每供应商最多一条，服务层保证）',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_supplier_bank_supplier` (`supplier_id`)
) COMMENT ='供应商银行账户（从属供应商，随主表全量维护）';

CREATE TABLE `md_supplier_attachment`
(
    `id`          bigint unsigned primary key auto_increment,
    `supplier_id` bigint unsigned not null comment '供应商ID（md_supplier.id）',
    `name`        varchar(255)  not null default '' comment '附件名称',
    `file_type`   varchar(16)   not null default 'IMAGE' comment '文件格式：IMAGE 图片 / VIDEO 视频 / DOC 文档 / OTHER 其它',
    `url`         varchar(512)  not null default '' comment '访问地址（OSS 等）',
    `priority`    int           not null default 0 comment '显示顺序（升序）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    KEY `idx_md_supplier_attachment_supplier` (`supplier_id`)
) COMMENT ='供应商附件（从属供应商，可物理删除）';

CREATE TABLE `md_supplier_category`
(
    `id`        bigint unsigned primary key auto_increment,
    `code`      varchar(64)     not null default '' comment '分类编码（租户内唯一，缺省由发号器生成）',
    `name`      varchar(128)    not null default '' comment '分类名称',
    `parent_id` bigint unsigned null default null comment '上级分类ID（同一租户内，根节点为 NULL；创建后不可修改）',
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
    `modifier`    varchar(64)    not null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_supplier_category_tenant_code` (`tenant_id`, `code`),
    KEY `idx_md_supplier_category_tenant_parent` (`tenant_id`, `parent_id`),
    KEY `idx_md_supplier_category_tenant_path` (`tenant_id`, `id_path`),
    KEY `idx_md_supplier_category_tenant_status` (`tenant_id`, `status`)
) COMMENT ='供应商分类字典（树形，按租户隔离）';

CREATE TABLE `md_supplier_log`
(
    `id`             bigint unsigned primary key auto_increment,
    `supplier_id`    bigint unsigned not null comment '供应商ID（md_supplier.id）',
    `action`         varchar(16)  not null comment '动作：CREATE / UPDATE',
    `changed_fields` json         null comment '变更字段名数组，包含 contacts / banks / attachments 等从表键',
    `old_value`      json         null comment '变更前快照（敏感字段已按 MaskType 掩码）',
    `new_value`      json         null comment '变更后快照（敏感字段已按 MaskType 掩码）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '操作者id（继承 InsertEntity）',
    `creator`     varchar(64)    not null comment '操作者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    KEY `idx_md_supplier_log_supplier` (`supplier_id`, `id`)
) COMMENT ='供应商变更日志（append-only，无 tenant_id，靠 supplier_id 隔离）';
