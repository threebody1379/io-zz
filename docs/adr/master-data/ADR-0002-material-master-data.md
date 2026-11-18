# ADR-0002 物料主数据建模（独立主数据服务）

- 状态：已被 ADR-0003 取代（仅条码子表、单位换算、编码规则三处；其余结论继续有效）
- 日期：2026-11-18
- 归属：`docs/adr/master-data/`
- 后续：[`ADR-0003`](./ADR-0003-material-master-data-landed-scope.md) 固化落地口径（条码回表并建 `tenant_id`、换算单源去 `to_unit_code`、编码走 infra 发号器）
- 相关：`io-zz-be/AGENT.md`、`docs/vibe/rules/be/zz-persistence.mdc`、`docs/vibe/skills/be/`、`zz-support-libs/dao-support-lib/.../UpsertTenantEntity.java`

## 背景

主数据将作为**独立服务**建设，不与现有电商（ECS）共享库表或部署单元。因此本 ADR 不再以 `goods_*` / `wms_*` / `tms_*` 为约束或复用对象，也不讨论 `goods_sku.material_id`、库存粒度迁移等集成问题——那些需要独立 ADR。

物料域首期需要自洽维护八类对象：物料、物料分类（树形）、计量单位、物料附件、物料扩展属性、物料单位换算、物料条码、分类-属性绑定。现有商品中心可作为形态参考（树形 `id_path`、属性定义 + 取值、附件直挂），但字段口径与隔离方式必须按主数据服务独立定义。

两条基础口径：

1. 租户隔离用 `tenant_id`（`TenantHandler` / `DataIsolationContext`），`store_id` 是履约门店，不参与主数据身份。
2. 按 `docs/vibe/rules/be/zz-persistence.mdc`，**可独立检索/管理的主档**才建 `tenant_id` 并继承 `UpsertTenantEntity`；**从属于主表的子表/关联表不建 `tenant_id`**，继承 `UpsertEntity` / `InsertEntity`，靠父表 ID 间接隔离。这与商品中心部分子表也带 `tenant_id` 的做法不同，以规范为准。

## 决策

### 1. 服务边界

- 新建独立 Maven 模块 `zz-server-mdm`：`zz-mdm-api`（对外契约）+ `zz-mdm-server`（实现），业务根包 `io.zz.mdm`，按 `io-zz-be/AGENT.md` 铁律与 `docs/vibe/skills/be/` 模板落地。
- 表前缀统一 `md_`（与 `ecs` 服务下用 `goods_` / `wms_` 的多域前缀惯例一致，不随服务名改成 `mdm_`）；REST 根路径 `/mdm/...`，各对象独立资源：`/mdm/material`、`/mdm/material-category`、`/mdm/unit`、`/mdm/material-attachment`、`/mdm/material-attr`、`/mdm/material-unit-conversion`、`/mdm/material-barcode`、`/mdm/material-category-attr`。
- 不访问、不引用电商侧任何表；跨系统消费只暴露稳定的 `id` / `code`，集成契约另开 ADR。
- 审计字段（`feature` / `ext` / `creator*` / `modifier*`）从基类继承，子类不重复声明。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键字段与约束 |
| --- | --- | --- | --- |
| 物料 | `md_material` | `UpsertTenantEntity` | `code`（租户内唯一、创建后不可变）、`name`、`spec`、`material_type`、`category_id` → 分类、`base_unit_code` → 单位、`shelf_life_days`、`batch_managed`、`expiry_managed`、`status`；`uk(tenant_id, code)`，普通索引 `(tenant_id, material_type)`、`(tenant_id, category_id)`。**不存 `barcode`**，条码统一在子表 |
| 物料分类 | `md_material_category` | `UpsertTenantEntity` | `code`、`name`、`parent_id`（根为 NULL）、`id_path`（如 `;1;5;`）、`priority`、`status`；`uk(tenant_id, code)`、`idx(parent_id)` |
| 计量单位 | `md_unit` | `UpsertTenantEntity` | `code`、`name`、`symbol`、`dimension`（`COUNT`/`WEIGHT`/`LENGTH`/`VOLUME`）、`decimal_places`、`status`；`uk(tenant_id, code)` |
| 物料附件 | `md_attachment`（与供应商附件合一，foundation 包） | `UpsertEntity` | `ref_type = MATERIAL`、`ref_id`（原 `material_id`）、`name`、`url`、`file_type`（`IMAGE`/`VIDEO`/`DOC`/`OTHER`）、`priority`；`idx(ref_type, ref_id)`；从属对象，可物理删除 |
| 物料扩展属性 | `md_material_attr`（定义）+ `md_material_attr_value`（取值） | 定义 `UpsertTenantEntity`；取值 `UpsertEntity` | 定义：`code`、`name`、`type`（`INPUT`/`SELECT`/`MULTI_SELECT`/`NUMBER`/`DATE`）、`options` JSON、`is_required`、`priority`、`status`，`uk(tenant_id, code)`；适用范围由 `md_material_category_attr` 表达，定义表不存 `category_id`。取值：`material_id`、`attr_id`、`attr_code` / `attr_name` 冗余、`attr_value`，`uk(material_id, attr_id)` |
| 物料单位换算 | `md_material_unit_conversion` | `UpsertEntity` | `material_id`、`from_unit_code`、`factor decimal(20,6) > 0`；**不存 `to_unit_code`**，恒为物料的 `base_unit_code`；`uk(material_id, from_unit_code)` |
| 物料条码 | `md_material_barcode` | `UpsertEntity` | `material_id`、`code`、`type`（`EAN13`/`UPC`/`INTERNAL`/`OTHER`）、`is_primary`；`uk(material_id, code)`；同一物料仅一条主条码由服务层保证 |
| 分类-属性绑定 | `md_material_category_attr` | `UpsertEntity` | `category_id`、`attr_id`、`is_required`、`priority`；`uk(category_id, attr_id)`、`idx(attr_id)` |

主档（物料、分类、单位、属性定义）统一 `status varchar(16) not null default 'ENABLE'`，取值 `ENABLE` / `DISABLE`，不物理删除；子表（附件、属性值、换算行、条码、分类-属性绑定）不设 `status`，随主对象生效或物理删除。`tenant_id` 只出现在主档，且由上下文注入，禁止请求体传入。

### 3. 分类树

- `parent_id` 根节点为 `NULL`；`id_path` 创建时计算一次，分号包裹且含自身（如 `;1;5;`），子树查询用 `id_path LIKE '%;<id>;%'`。
- 上级分类创建后不可修改，避免重算整棵子树；确需调整层级走「新增 + 数据搬迁」，另开 ADR。
- 禁用分类前校验：存在启用子分类或启用物料引用时拒绝。

### 4. 计量单位与换算

- `md_unit.dimension` 限定可换算范围；物料 `base_unit_code` 与该物料换算行 `from_unit_code` 的 `dimension` 必须一致。
- 只维护「**辅助单位 → 基础单位**」单向换算，语义为 `1 from_unit = factor base_unit`。不存反向行、不存 `to_unit_code`，避免 A→B / B→A 不一致与成环。
- 跨辅助单位折算经基础单位：`Q_base = Q_from × factor_from`，`Q_to = Q_base ÷ factor_to`。
- 单位被物料设为 `base_unit_code` 或被换算行引用时禁止禁用；物料禁用后，子表在查询侧统一过滤，不做级联状态更新。

### 5. 扩展属性

- 属性定义不再持有 `category_id`，适用范围由 `md_material_category_attr` 表达：**未被任何分类绑定 = 全局可用**；一旦绑定了分类，则只在该分类及其子树生效。
- `type` 决定录入与校验方式，`options` 存 `SELECT` / `MULTI_SELECT` 选项。
- 一个物料对同一属性只存一条取值；多选用 JSON 数组写入 `attr_value`，不按选项拆行，因此唯一键为 `(material_id, attr_id)`。
- 绑定关系新增/删除/改分类时不自动搬迁已有取值，需显式迁移，避免隐式数据漂移。

### 6. 条码、附件与编码

- 条码以 `md_material_barcode` 为唯一真源，`md_material` 不冗余 `barcode`；列表需要展示主条码时由服务端 join 拼装返回。
- 同一物料可有多条条码，最多一条 `is_primary = 1`；`type` 区分编码体系；条码删除走子表物理删除。
- 条码在**租户内跨物料唯一**由服务层 join `md_material.tenant_id` 校验保证，数据库唯一键只到 `(material_id, code)`；不为该约束在子表冗余 `tenant_id`。
- 附件首期只挂物料，不引入通用 `ref_type`；后续出现多宿主再通用化，并另开 ADR。
- 物料编码由服务端生成，创建后不可变；编码规则由主数据服务自持，不依赖电商侧编码能力或字典表。
- 枚举（`material_type` / `status` / `file_type` / `barcode.type` 等）由后端 `web-options` 下发，前端只做展示映射，不作为唯一真源。

### 7. 不在本 ADR 范围

- 与商品、SKU、库存、采购的映射、事件与 API 集成。
- 供应商、组织/门店、编码规则管理界面。
- 跨物料的全局单位换算表（本 ADR 只做物料维度换算）。

## 表设计

以下是字段级设计，可直接作为全新环境 `zz-server-md` 的建表脚本基线。实体类仍按 `UpsertTenantEntity` / `UpsertEntity` 继承对应基类，不重复声明基类字段；DDL 中显式列出是为了完整表达表结构。组织字段（`org_id` / `org_name`）不在本期范围，见决策 §7。

### md_material

```sql
CREATE TABLE `md_material`
(
    `id`              bigint unsigned primary key auto_increment,
    `code`            varchar(64)   not null default '' comment '物料编码（租户内唯一，服务端生成，创建后不可变）',
    `name`            varchar(255)  not null default '' comment '物料名称',
    `spec`            varchar(255)  not null default '' comment '规格型号',
    `material_type`   varchar(16)   not null default 'FG' comment '物料类型：RAW 原料 / WIP 半成品 / FG 成品 / PACK 包材 / CONSUMABLE 耗材',
    `category_id`     bigint unsigned null default null comment '所属分类ID（md_material_category.id）',
    `base_unit_code`  varchar(64)   not null default '' comment '基础计量单位编码（md_unit.code）',
    `shelf_life_days` int           null default null comment '保质期（天），NULL 表示不管理',
    `batch_managed`   tinyint(1)    not null default 0 comment '是否批次管理：0 否 / 1 是',
    `expiry_managed`  tinyint(1)    not null default 0 comment '是否效期管理：0 否 / 1 是',
    `status`          varchar(16)   not null default 'ENABLE' comment '状态：ENABLE / DISABLE',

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
```

### md_material_category

```sql
CREATE TABLE `md_material_category`
(
    `id`        bigint unsigned primary key auto_increment,
    `code`      varchar(64)     not null default '' comment '分类编码（租户内唯一）',
    `name`      varchar(128)    not null default '' comment '分类名称',
    `parent_id` bigint unsigned null default null comment '上级分类ID，根节点为 NULL',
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
    KEY `idx_md_material_category_parent` (`parent_id`),
    KEY `idx_md_material_category_tenant_status` (`tenant_id`, `status`)
) COMMENT ='物料分类（树形）';
```

### md_unit

```sql
CREATE TABLE `md_unit`
(
    `id`             bigint unsigned primary key auto_increment,
    `code`           varchar(64)     not null default '' comment '单位编码（租户内唯一，如 PCS/BOX/KG/M）',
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
) COMMENT ='计量单位';
```

### md_attachment（物料/供应商附件合一）

```sql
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
) COMMENT ='MDM 通用附件（物料/供应商合一，靠 ref_type + ref_id 隔离，可物理删除）';
```

### md_material_attr

```sql
CREATE TABLE `md_material_attr`
(
    `id`          bigint unsigned primary key auto_increment,
    `code`        varchar(64)  not null default '' comment '属性编码（租户内唯一）',
    `name`        varchar(128) not null default '' comment '属性名称',
    `type`        varchar(16)  not null default 'INPUT' comment '录入方式：INPUT / SELECT / MULTI_SELECT / NUMBER / DATE',
    `options`     json         null comment 'SELECT/MULTI_SELECT 选项，JSON 数组，每项含 value/label',
    `is_required` tinyint(1)   not null default 0 comment '适用范围内是否必填：0 否 / 1 是',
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
```

### md_material_attr_value

```sql
CREATE TABLE `md_material_attr_value`
(
    `id`          bigint unsigned primary key auto_increment,
    `material_id` bigint unsigned not null comment '物料ID',
    `attr_id`     bigint unsigned not null comment '属性定义ID（md_material_attr.id）',
    `attr_code`   varchar(64)  not null default '' comment '属性编码（冗余，便于展示/过滤）',
    `attr_name`   varchar(128) not null default '' comment '属性名称（冗余）',
    `attr_value`  varchar(512) not null default '' comment '属性值：SELECT 存选项 value；MULTI_SELECT 存 JSON 数组；NUMBER/DATE 存格式化文本',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_attr_value_material_attr` (`material_id`, `attr_id`),
    KEY `idx_md_material_attr_value_attr` (`attr_id`)
) COMMENT ='物料扩展属性值（一个物料同一属性一条）';
```

### md_material_unit_conversion

```sql
CREATE TABLE `md_material_unit_conversion`
(
    `id`             bigint unsigned primary key auto_increment,
    `material_id`    bigint unsigned not null comment '物料ID',
    `from_unit_code` varchar(64)     not null comment '辅助单位编码（md_unit.code）',
    `factor`         decimal(20, 6)  not null comment '换算系数：1 from_unit = factor 基础单位（服务层校验 > 0）',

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
```

### md_material_barcode

```sql
CREATE TABLE `md_material_barcode`
(
    `id`          bigint unsigned primary key auto_increment,
    `material_id` bigint unsigned not null comment '物料ID',
    `code`        varchar(64)  not null default '' comment '条码值',
    `type`        varchar(16)  not null default 'INTERNAL' comment '条码类型：EAN13 / UPC / INTERNAL / OTHER',
    `is_primary`  tinyint(1)   not null default 0 comment '是否主条码：0 否 / 1 是（每个物料最多一条，服务层保证）',

    `feature`     bigint unsigned not null default 0 comment '特性标识。bit 位标识不同的特性',
    `ext`         json           null comment '额外信息，使用 json 便于查询',
    `creator_id`  bigint         not null comment '创建者id',
    `creator`     varchar(64)    not null comment '创建者',
    `create_time` datetime(3)    not null default current_timestamp(3),
    `modifier_id` bigint         null comment '更新者id',
    `modifier`    varchar(64)    null comment '更新者',
    `modify_time` datetime(3)    not null default current_timestamp(3) on update current_timestamp(3),
    UNIQUE KEY `uk_md_material_barcode_material_code` (`material_id`, `code`),
    KEY `idx_md_material_barcode_code` (`code`)
) COMMENT ='物料条码（一物多码，主条码唯一由服务层保证）';
```

### md_material_category_attr

```sql
CREATE TABLE `md_material_category_attr`
(
    `id`          bigint unsigned primary key auto_increment,
    `category_id` bigint unsigned not null comment '分类ID（md_material_category.id）',
    `attr_id`     bigint unsigned not null comment '属性定义ID（md_material_attr.id）',
    `is_required` tinyint(1)     not null default 0 comment '覆盖属性定义在本分类下的必填设置',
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
```

## 后果

正向：

- 主数据服务自洽，八类对象在同一域内闭环，不背电商历史表结构包袱。
- 主档隔离与唯一键口径统一为「`tenant_id` + `status` 启停」，子表按规范靠父 ID 隔离，不重复建租户列。
- 换算单向收敛到基础单位，属性定义与取值分离，分类树支持一次查询取子树，后续扩展有稳定形态。
- 一条物料多条码、属性按分类复用都不需要再改主表结构，后补成本被前移。
- 字段级表设计已给出，可直接作为新服务建表脚本基线，减少实现期的口径分歧。

代价与约束：

- 新服务 + 9 张表（属性定义/取值、条码、分类属性绑定各计一张）首期建设量较大，需要建库、网关路由、前端入口与迁移脚本。
- 与电商尚无映射，短期内物料主数据不会被业务消费；集成需另开 ADR。
- 分类 `id_path` 创建后不变，调整层级要新增并搬迁数据，操作成本较高。
- 子表不带 `tenant_id`，任何按属性/换算/附件/条码的独立检索必须先经父表约束，不能脱离物料上下文做全局查询。
- 条码跨物料唯一与「一条物料仅一条主条码」由服务层保证，不是数据库硬约束；主条码展示需要 join。
- 属性绑定关系变化不自动搬迁已有取值，需显式迁移；`md_material_attr_value` 的 `attr_code` / `attr_name` 为展示冗余，属性改名时需同步。
