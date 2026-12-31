# ADR-0006 供应商主数据：七表聚合、树形分类与变更日志，不复用物流承运商档案

- 状态：提议
- 日期：2026-11-18
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0002` §7 将供应商列为物料主数据范围外；本 ADR 补齐供应商主数据的归属与建模决策，并替代本文件此前「单表、无子表」的草稿

## 背景

1. 主数据服务 `zz-server-mdm` 已有物料（`ADR-0002` / `ADR-0003` / `ADR-0004`）与行政区划（`ADR-0005`）两类主档，但供应商尚无主数据身份。后续采购、对账、质量等业务若各自维护供应商，会出现同一供应商多套编码与名称。
2. 仓库内已有 `tms_supplier` / `io.zz.ecs.tms.entity.LogisticsSupplier`，但它是电商物流域的**承运商档案**：字段只有 `type`（`SF` / `MOCK`）、`description`、`priority`，由 `tms_express_order.supplier_id` 直接引用，用于选择快递承运商与对接其运单能力。它不是跨业务线复用的供应商主数据。
3. `docs/adr/master-data/README.md` 规定电商侧 `goods_*` / `wms_*` / `tms_*` 不作为主数据设计的输入或复用对象；`ADR-0002` §7 也已把供应商明确排除。因此不能把 `tms_supplier` 扩张成供应商主数据，也不能让 mdm 反向依赖 ECS 表。
4. 业务侧已明确供应商主数据需要 7 张表：核心主表、联系人（一对多）、银行账户（一对多）、地址（一对多，字段参照 ECS `MemberAddress`）、附件（一对多）、供应商分类字典、变更日志。据此本 ADR 采用聚合模型，并为该主档引入乐观锁与审计日志。附件只记录文件名称、格式与访问地址，不承载资质类型与有效期语义（与物料附件口径一致）。
5. 表名前缀统一采用仓库既有 `md_` 惯例：物料 / 区划主档已使用 `md_`，供应商族不引入 `mdm_` 例外，避免同一主数据域出现两套表名风格。
6. 供应商分类按树形建模：与物料分类（`ADR-0004`）保持一致的 `parent_id` + `id_path` 口径，供层级展示与祖先 / 子孙查询；本决策取代此前「一级平铺、层级另开 ADR」的草稿口径。分类树只承载层级归属，不引入属性继承或子树汇总——本期无此类消费方，避免为未落地场景背负 `id_path` 维护成本。
7. 物料分类与供应商分类结构同构，已合并为统一分类字典 `md_category`；物料与供应商扩展属性也合并为 `md_attr`。两者均以 `type = MATERIAL / SUPPLIER` 区分，后端统一暴露 `/category` 与 `/attr`，由请求体显式传 type；前端保留两套分类页面入口，底层共用同一套 API。

## 决策

### 1. 归属与边界

- 在 `zz-server-mdm` 新增包 `io.zz.mdm.supplier`，服务内路径 `/supplier/**`，网关对外路径 `/mdm/supplier/**`，前端代理 `/api/mdm/**`。分类管理走 foundation 的 `/category/**`（请求体 `type = SUPPLIER`）。前端 API 追加 `api/mdm/supplier.ts`；前端页面目录按后端包对齐（`foundation` / `material` / `supplier` / `region`）：供应商主档页面放 `views/mdm/supplier/supplier/`，菜单路径 `/mdm/supplier/supplier`（C 菜单 path 即页面目录，不设转发页）。供应商分类不设独立菜单与页面，改由「通用 > 分类」(`views/mdm/foundation/category/`，菜单 `/mdm/foundation/category`) 页内切换 `type = SUPPLIER` 维护；物料 / 供应商分类与属性共用一套通用页。
- 供应商主表 `md_supplier`；联系人、银行账户、地址、附件、日志与分类改用 foundation 通用表 `md_contact` / `md_bank` / `md_address` / `md_attachment` / `md_log` / `md_category`。前五张从表由 `ref_type = SUPPLIER` 区分归属，当前仅附件 / 日志与物料共用，联系人 / 银行账户 / 地址的 `ref_type` 目前只有 `SUPPLIER`（预留物料等主档后续复用）；分类由 `type = SUPPLIER` 区分。表名统一 `md_` 前缀，`mdm` 仅作为服务名、根包与 URL 前缀出现，不进入表名。后续新增主档沿用 `md_`，变更前缀需另开 ADR。
- 不修改、不迁移、不复用 `tms_supplier` / `LogisticsSupplier` / `tms_express_order.supplier_id`。物流承运商档案继续归 ECS TMS 域；供应商主数据即使存在 `LOGISTICS` 类型，也只是主数据自持的身份记录，不代表已与物流域打通。两者的映射或替代需另开 ADR。
- 不在物料、行政区划或其他主档上加供应商字段；不引入 `org_id` / `org_name` / `store_id` 作为供应商身份或隔离维度（延续 `ADR-0002` §7 的范围口径）。
- 跨系统消费只承诺稳定的 `id` / `code`；不发领域事件，也不在本 ADR 内定义 Feign 契约或 SQL 外键。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 供应商主表 | `md_supplier` | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变；`tax_no` 租户内非空唯一；`category_id` → 分类；`status` 启停；`version` 聚合乐观锁 |
| 联系人 | `md_contact`（foundation 通用表） | `UpsertEntity` | `ref_type = SUPPLIER`、`ref_id`（原 `supplier_id`）；`name` / `department` / `phone` / `email` / `priority`；`feature` 位 `PRIMARY` 标记主联系人，每主档最多一条（服务层保证） |
| 银行账户 | `md_bank`（foundation 通用表） | `UpsertEntity` | `ref_type = SUPPLIER`、`ref_id`（原 `supplier_id`）；`bank_name` / `bank_branch` / `account_name` / `account_no` / `account_type` / `priority`；`feature` 位 `DEFAULT` 标记默认账户，每主档最多一条（服务层保证） |
| 地址 | `md_address`（foundation 通用表，字段参照 ECS `MemberAddress`） | `UpsertEntity` | `ref_type = SUPPLIER`、`ref_id`（原 `supplier_id`）；`contact_name` / `contact_phone` / `province(_code)` / `city(_code)` / `district(_code)` / `town(_code)` / `detail` / `priority`；`feature` 位 `DEFAULT` 标记默认地址，每主档最多一条（服务层保证） |
| 附件 | `md_attachment`（与物料附件合一，foundation 包） | `UpsertEntity` | `ref_type = SUPPLIER`、`ref_id`（原 `supplier_id`）；`name` / `file_type`（文件格式）/ `url` / `priority`；可物理删除 |
| 供应商分类字典 | `md_category`（`type = SUPPLIER`，与物料分类合一） | `UpsertTenantEntity` | `code` 租户内按 type 唯一；`name` / `priority` / `status`；**树形**：`parent_id`（同类型、根为 NULL，创建后不可修改）+ `id_path`（分号包裹、含自身，如 `;1;5;`）；仅层级归属，不承载属性继承 / 子树汇总 |
| 变更日志 | `md_log`（与物料日志合一，foundation 包） | `InsertEntity` | append-only；`ref_type = SUPPLIER`、`ref_id`（原 `supplier_id`）/ `action` / `summary` / `old_value` / `new_value`；无 `tenant_id`、无 `modifier*` 列 |

主表与分类字典建 `tenant_id` 并用 `status = ENABLE / DISABLE` 启停、不物理删除；联系人 / 银行账户 / 地址 / 附件 / 日志**不建 `tenant_id`**，靠 `ref_type + ref_id` 间接隔离，从表随主对象维护或物理删除，不设 `status`。

### 3. 身份、隔离与并发

- 主表与分类字典的 `tenant_id` 由 `TenantHandler` / `DataIsolationContext` 注入，审计列由后端从 `WebOperator` 注入，请求体禁止传入。从表被 `TenantHandler` 跳过后，任何以从表为入口的查询都必须先用主表确认归属；本决策不提供从表独立查询接口，统一随主表装配。
- 主表 `code`：缺省由发号器生成；允许显式传入以支持历史导入 / 外部编码接入，唯一性由 `uk(tenant_id, code)` 保证，重复按 `INVALID_PARAMS` 拒绝，创建后不可变。
- 主表 `tax_no`：可空，服务层把空串规范化为 `NULL` 后落库；`uk(tenant_id, tax_no)` 只约束非空值（MySQL 允许多个 `NULL`）。该列用 `@EncryptField(maskType = MaskType.TAXPAYER_NO)` 加密存储，确定性密文仍支持等值唯一约束；密文列长度预留为明文 2 倍。
- 主表 `version int unsigned`：因为联系人 / 银行账户 / 地址 / 附件是与主表一起提交的聚合，更新时先执行 `update ... set version = version + 1 where id = ? and version = ?` 抢占版本，影响 0 行直接返回「已被他人修改，请刷新后重试」，**在写从表之前**拦截。仅改从表也推进版本；列表 / 详情返回 `version`，更新必须回传。未使用 MyBatis-Plus `@Version` 插件。
- 分类树只做层级归属：新增 / 移动节点时由服务层校验 `parent_id` 属于同一租户且 `type = SUPPLIER`，计算 `id_path`（分号包裹、含自身），并同步重写子树的 `id_path`；根节点 `parent_id = NULL` 且创建后不可修改，避免跨租户、跨类型挂接。所有分类查询 / 发号 / 重码校验都带 `type` 约束，物料与供应商两棵森林互不可见；`type` 创建后不可修改。供应商只挂到具体节点，`categoryId` 为等值过滤（不含子孙）；需要按子树汇总或继承分类属性时另开 ADR。
- 供应商分类字典被启用的供应商引用时禁止禁用，禁用不做子树级联，子孙仍保留各自 `status`，仅被引用节点本身参与可选性过滤；供应商禁用不做从表级联状态更新，只在查询侧过滤可选性。未来采购单等外部引用后的禁用校验随集成 ADR 定义。

### 4. 编码与枚举

- 在现有 `io.zz.mdm.material.MdmSceneCode` 中新增 `SUPPLIER = "MD_SUPPLIER"` 与 `SUPPLIER_CATEGORY = "MD_SUPPLIER_CATEGORY"`，与物料场景共用该文件（该接口仍带 `material` 包名属已知技术债，重构到公共包另开 ADR）。
- infra 侧 `seqno_scene` 需配置：`MD_SUPPLIER` → `pattern = MDS${seq:6}`；`MD_SUPPLIER_CATEGORY` → `pattern = MDSC${seq:6}`；两者 `owner = ["mdm-server"]`、`reset_type = NONE`。未配置或取号失败时创建接口显式失败，不降级为雪花 ID 或伪造编码。
- `supplier_type`：`GOODS` 物料供应商 / `SERVICE` 服务供应商 / `LOGISTICS` 物流承运商 / `OTHER` 其他，未指定默认 `OTHER`。
- `md_attachment.file_type`：文件格式 `IMAGE` 图片 / `VIDEO` 视频 / `DOC` 文档 / `OTHER` 其它，未指定默认 `IMAGE`；与物料附件共用 foundation `Attachment.FileTypeEnum`，不承载资质类型语义。
- `md_bank.account_type`：`PUBLIC` 对公账户 / `PRIVATE` 私人账户，未指定默认 `PUBLIC`。
- 枚举（`supplier_type` / `file_type` / `account_type` / `status`）由 `/supplier/web-options` 与 `/category/web-options`（`types` / `statuses`）下发，前端只做展示映射，不作为唯一真源。

### 5. 聚合写入、装配与审计

- 联系人 / 银行账户 / 地址 / 附件随主表 upsert 全量维护：服务层写入时固定回填 `ref_type = SUPPLIER`、`ref_id = supplier.id`，查询也按该条件收窄；`null` 表示不改、空列表表示清空；唯一键异常与并发冲突统一翻译为业务错误，不暴露数据库异常。
- 主联系人 / 默认账户 / 默认地址用 `feature` 位表达（与 `md_material_barcode.feature` 的 `PRIMARY` 写法一致），每主档最多一条由服务层保证；MySQL 无部分唯一索引，这是已知代价。
- `detail` 默认装配联系人 / 银行账户 / 地址 / 附件；`list` / `page` 默认不装配，按需传 `needContacts` / `needBanks` / `needAddresses` / `needAttachments`。变更日志只在 `needLogs = true` 时装配。所有从表批量查询 `.last("limit 10000")` 且先经主表确认归属。
- `md_log`（`ref_type = SUPPLIER`）只在**实际发生变更**时追加：`action = CREATE | UPDATE`，`summary` 由前后快照 diff 得出（忽略技术字段），`contacts` / `banks` / `addresses` / `attachments` 这类从表键差异也会体现在摘要中，不再存 `changed_fields`。快照为完整供应商 DTO，但 `taxNo`、联系人 `phone` / `email`、银行账户 `accountNo`、地址 `contactPhone` 必须先按 `MaskType` 掩码再序列化，日志表不存这些明文。
- 日志不提供独立查询接口，也不替代集成事件：它用于治理审计与排障，跨系统变更通知另开 ADR。

### 6. 写入校验与检索

- `name` 必填（去除首尾空格后非空）；`supplier_type` / `status` / `file_type` / `account_type` 非法值由后端枚举反序列化拦截。
- 供应商只能引用同一租户且 `ENABLE` 的分类；`category_id` 可为空，表示未分类。
- 联系人 `phone` / `email` 用 `@EncryptField`（`MOBILE` / `EMAIL`）加密，银行账户 `account_no` 用 `@EncryptField(maskType = MaskType.BANK_CARD)` 加密，地址 `contact_phone` 用 `@EncryptField(maskType = MaskType.MOBILE)` 加密；加密列只支持等值 / IN 查询，不支持 LIKE，因此不纳入 `keyword` 检索。
- `POST /supplier/page|list` 支持：`keyword` 匹配 `code` / `name` / `short_name`（OR），`codeLike` 前缀 / 模糊匹配，`taxNo` 精确匹配，`supplierType` / `categoryId` / `status` 等值过滤；默认按 `id DESC` 排序。
- 分类字典走通用 `/category/page|list|tree|detail|upsert`，请求体传 `type = SUPPLIER`；`keyword` 匹配 `code` / `name`；`tree` 遵循 `AGENT.md` §7.2 的 `TreeReq.rootId + direction` 约定，按 `id_path` 取祖先 / 子孙，节点 DTO 为 `CategoryTreeNodeDTO`（底层实体 `md_category` 的 `Category`）。不提供独立 `stat` 接口。

### 7. 不做的事

- 不建供应商-物料关系、采购价目表、付款条件、资质/有效期管理及其到期提醒任务。
- 不与采购单、收货、结算、质量、ECS 物流域做映射、事件或 API 集成。
- 不迁移 `tms_supplier`，不改动 `tms_express_order.supplier_id` 的含义。
- 不引入行政区划编码 / 组织 / 门店作为供应商**主表字段**或隔离维度；省 / 市 / 区县 / 乡镇编码仅作为地址子表的展示与选择数据（来自 `/region`），不参与租户隔离或供应商过滤。
- 不提供联系人 / 银行账户 / 附件 / 日志的独立增删改查接口，也不把多租户共享分类、子树汇总纳入本期；分类不绑定属性。

## 表设计

以下 DDL 作为全新环境 `zz-server-mdm` 的建表基线；服务未发布前直接维护进 `io-zz-be/zz-server-mdm/server/src/test/resources/mysql/mdm.sql`，不另写存量迁移语句。标有「加密存储」的列在实体上必须配 `@EncryptField`，不要再加 `@TableField(typeHandler = ...)`。供应商分类字典已并入 `md_category`（`type = SUPPLIER`），DDL 见 `ADR-0002` §表设计，此处不再重复。

```sql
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

-- 附件改用通用表 md_attachment（见 ADR-0002），ref_type = SUPPLIER，DDL 不再在此重复

-- 供应商分类字典改用通用表 md_category（type = SUPPLIER，见 ADR-0002），DDL 不再在此重复

-- 日志改用通用表 md_log（见 ADR-0004），ref_type = SUPPLIER，DDL 不再在此重复
```

## 后果

### 正面

- 供应商主表加通用从表覆盖身份、多联系人、多对公账户、多地址、附件、分类字典与审计日志（联系人 / 银行账户 / 地址 / 附件 / 日志 / 分类字典均放 foundation，后续可复用于其它主档），模型一次成型，避免后续靠 `ext` JSON 承担结构化关联查询；分类字典按树建模，层级展示与祖先/子孙查询可直接走 `id_path`，与物料分类口径一致。
- 主表与分类字典隔离、从表靠 `ref_type + ref_id` 间接隔离（供应商固定 `ref_type = SUPPLIER`），口径与 `zz-persistence.mdc` 及 `ADR-0004` 的越权防护规则一致。
- 聚合乐观锁把「子表全量覆盖」的并发风险收敛到版本冲突上；变更日志与敏感字段掩码让治理审计可用且不引入明文扩散。

### 代价与注意

- 表名前缀统一为 `md_`，与物料 / 区划主档一致；`mdm` 仅作为服务名、根包与 URL 前缀出现，不进入表名，无需维护前缀例外。
- 通用从表加聚合装配 / 版本 / 日志使首期实现量明显高于单表方案；从表不提供独立接口，所有入口都必须经主表校验归属，且查询必须带 `ref_type = SUPPLIER`。
- 主联系人 / 默认账户 / 默认地址唯一由服务层保证，MySQL 无部分唯一索引；并发下理论上可能出现两条标记，需通过版本冲突尽量收敛。
- 分类树需额外维护 `parent_id` / `id_path`，移动节点必须同步重写子树路径并做租户内校验，写入约束高于平铺字典；本期不提供属性继承 / 子树汇总，层级带来的消费方仍待后续 ADR 明确。
- 分类与物料共用 `md_category` 后，所有查询 / 发号 / 引用校验必须带 `type = SUPPLIER`，漏掉条件会串到物料分类；两套接口与页面的合并留待后续 ADR，本期只统一存储与实体。
- 敏感字段加密后只支持等值 / IN 查询，`keyword` 不能覆盖电话、邮箱与银行账号；密文列长度已按约 2 倍预留，修改明文列宽时必须同步评估。
- 日志快照中的敏感字段被掩码，无法用于按原值追溯；如需明文审计需另开 ADR 设计受控访问方案。
- 创建依赖 infra 发号器：`MD_SUPPLIER` / `MD_SUPPLIER_CATEGORY` 场景未配置或 infra 不可用时创建接口直接失败，这是显式失败而非降级。
- `MdmSceneCode` 仍位于 `io.zz.mdm.material` 包内，供应商场景加入后包名与职责不完全匹配；重构到公共包需另开 ADR。
