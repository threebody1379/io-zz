# ADR-0006 供应商主数据：六表聚合、树形分类与变更日志，不复用物流承运商档案

- 状态：提议
- 日期：2026-11-18
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0002` §7 将供应商列为物料主数据范围外；本 ADR 补齐供应商主数据的归属与建模决策，并替代本文件此前「单表、无子表」的草稿

## 背景

1. 主数据服务 `zz-server-mdm` 已有物料（`ADR-0002` / `ADR-0003` / `ADR-0004`）与行政区划（`ADR-0005`）两类主档，但供应商尚无主数据身份。后续采购、对账、质量等业务若各自维护供应商，会出现同一供应商多套编码与名称。
2. 仓库内已有 `tms_supplier` / `io.zz.ecs.tms.entity.LogisticsSupplier`，但它是电商物流域的**承运商档案**：字段只有 `type`（`SF` / `MOCK`）、`description`、`priority`，由 `tms_express_order.supplier_id` 直接引用，用于选择快递承运商与对接其运单能力。它不是跨业务线复用的供应商主数据。
3. `docs/adr/master-data/README.md` 规定电商侧 `goods_*` / `wms_*` / `tms_*` 不作为主数据设计的输入或复用对象；`ADR-0002` §7 也已把供应商明确排除。因此不能把 `tms_supplier` 扩张成供应商主数据，也不能让 mdm 反向依赖 ECS 表。
4. 业务侧已明确供应商主数据需要 6 张表：核心主表、联系人（一对多）、银行账户（一对多）、附件（一对多）、供应商分类字典、变更日志。据此本 ADR 采用聚合模型，并为该主档引入乐观锁与审计日志。附件只记录文件名称、格式与访问地址，不承载资质类型与有效期语义（与物料附件口径一致）。
5. 表名前缀统一采用仓库既有 `md_` 惯例：物料 / 区划主档已使用 `md_`，供应商族不引入 `mdm_` 例外，避免同一主数据域出现两套表名风格。
6. 供应商分类按树形建模：与物料分类（`ADR-0004`）保持一致的 `parent_id` + `id_path` 口径，供层级展示与祖先 / 子孙查询；本决策取代此前「一级平铺、层级另开 ADR」的草稿口径。分类树只承载层级归属，不引入属性继承或子树汇总——本期无此类消费方，避免为未落地场景背负 `id_path` 维护成本。

## 决策

### 1. 归属与边界

- 在 `zz-server-mdm` 新增包 `io.zz.mdm.supplier`，服务内路径 `/supplier/**` 与 `/supplier-category/**`，网关对外路径 `/mdm/supplier/**`、`/mdm/supplier-category/**`，前端代理 `/api/mdm/**`。前端 API 追加 `api/mdm/supplier.ts`，管理页放 `views/mdm/supplier/`，菜单路径 `/mdm/supplier`。
- 6 张表统一使用 `md_` 前缀：`md_supplier`、`md_supplier_contact`、`md_supplier_bank`、`md_supplier_attachment`、`md_supplier_category`、`md_supplier_log`。与物料 / 区划主档保持一致；`mdm` 仅作为服务名、根包与 URL 前缀出现，不进入表名。后续新增主档沿用 `md_`，变更前缀需另开 ADR。
- 不修改、不迁移、不复用 `tms_supplier` / `LogisticsSupplier` / `tms_express_order.supplier_id`。物流承运商档案继续归 ECS TMS 域；供应商主数据即使存在 `LOGISTICS` 类型，也只是主数据自持的身份记录，不代表已与物流域打通。两者的映射或替代需另开 ADR。
- 不在物料、行政区划或其他主档上加供应商字段；不引入 `org_id` / `org_name` / `store_id` 作为供应商身份或隔离维度（延续 `ADR-0002` §7 的范围口径）。
- 跨系统消费只承诺稳定的 `id` / `code`；不发领域事件，也不在本 ADR 内定义 Feign 契约或 SQL 外键。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 供应商主表 | `md_supplier` | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变；`tax_no` 租户内非空唯一；`category_id` → 分类；`status` 启停；`version` 聚合乐观锁 |
| 联系人 | `md_supplier_contact` | `UpsertEntity` | `supplier_id`；`name` / `department` / `phone` / `email` / `priority`；`feature` 位 `PRIMARY` 标记主联系人，每供应商最多一条（服务层保证） |
| 银行账户 | `md_supplier_bank` | `UpsertEntity` | `supplier_id`；`bank_name` / `bank_branch` / `account_name` / `account_no` / `account_type` / `priority`；`feature` 位 `DEFAULT` 标记默认账户，每供应商最多一条（服务层保证） |
| 附件 | `md_supplier_attachment` | `UpsertEntity` | `supplier_id`；`name` / `file_type`（文件格式）/ `url` / `priority`；可物理删除 |
| 供应商分类字典 | `md_supplier_category` | `UpsertTenantEntity` | `code` 租户内唯一；`name` / `priority` / `status`；**树形**：`parent_id`（根为 NULL，创建后不可修改）+ `id_path`（分号包裹、含自身，如 `;1;5;`）；仅层级归属，不承载属性继承 / 子树汇总 |
| 变更日志 | `md_supplier_log` | `InsertEntity` | append-only；`supplier_id` / `action` / `changed_fields` / `old_value` / `new_value`；无 `tenant_id`、无 `modifier*` 列 |

主表与分类字典建 `tenant_id` 并用 `status = ENABLE / DISABLE` 启停、不物理删除；三张从表与日志表**不建 `tenant_id`**，靠 `supplier_id` 间接隔离，从表随主对象维护或物理删除，不设 `status`。

### 3. 身份、隔离与并发

- 主表与分类字典的 `tenant_id` 由 `TenantHandler` / `DataIsolationContext` 注入，审计列由后端从 `WebOperator` 注入，请求体禁止传入。从表被 `TenantHandler` 跳过后，任何以从表为入口的查询都必须先用主表确认归属；本决策不提供从表独立查询接口，统一随主表装配。
- 主表 `code`：缺省由发号器生成；允许显式传入以支持历史导入 / 外部编码接入，唯一性由 `uk(tenant_id, code)` 保证，重复按 `INVALID_PARAMS` 拒绝，创建后不可变。
- 主表 `tax_no`：可空，服务层把空串规范化为 `NULL` 后落库；`uk(tenant_id, tax_no)` 只约束非空值（MySQL 允许多个 `NULL`）。该列用 `@EncryptField(maskType = MaskType.TAXPAYER_NO)` 加密存储，确定性密文仍支持等值唯一约束；密文列长度预留为明文 2 倍。
- 主表 `version int unsigned`：因为联系人 / 银行账户 / 附件是与主表一起提交的聚合，更新时先执行 `update ... set version = version + 1 where id = ? and version = ?` 抢占版本，影响 0 行直接返回「已被他人修改，请刷新后重试」，**在写从表之前**拦截。仅改从表也推进版本；列表 / 详情返回 `version`，更新必须回传。未使用 MyBatis-Plus `@Version` 插件。
- 分类树只做层级归属：新增 / 移动节点时由服务层校验 `parent_id` 属于同一租户，计算 `id_path`（分号包裹、含自身），并同步重写子树的 `id_path`；根节点 `parent_id = NULL` 且创建后不可修改，避免跨租户挂接。供应商只挂到具体节点，`categoryId` 为等值过滤（不含子孙）；需要按子树汇总或继承分类属性时另开 ADR。
- 供应商分类字典被启用的供应商引用时禁止禁用，禁用不做子树级联，子孙仍保留各自 `status`，仅被引用节点本身参与可选性过滤；供应商禁用不做从表级联状态更新，只在查询侧过滤可选性。未来采购单等外部引用后的禁用校验随集成 ADR 定义。

### 4. 编码与枚举

- 在现有 `io.zz.mdm.material.MdmSceneCode` 中新增 `SUPPLIER = "MD_SUPPLIER"` 与 `SUPPLIER_CATEGORY = "MD_SUPPLIER_CATEGORY"`，与物料场景共用该文件（该接口仍带 `material` 包名属已知技术债，重构到公共包另开 ADR）。
- infra 侧 `seqno_scene` 需配置：`MD_SUPPLIER` → `pattern = MDS${seq:6}`；`MD_SUPPLIER_CATEGORY` → `pattern = MDSC${seq:6}`；两者 `owner = ["mdm-server"]`、`reset_type = NONE`。未配置或取号失败时创建接口显式失败，不降级为雪花 ID 或伪造编码。
- `supplier_type`：`GOODS` 物料供应商 / `SERVICE` 服务供应商 / `LOGISTICS` 物流承运商 / `OTHER` 其他，未指定默认 `OTHER`。
- `md_supplier_attachment.file_type`：文件格式 `IMAGE` 图片 / `VIDEO` 视频 / `DOC` 文档 / `OTHER` 其它，未指定默认 `IMAGE`；与物料附件 `MaterialAttachment.FileTypeEnum` 保持一致，不承载资质类型语义。
- `md_supplier_bank.account_type`：`PUBLIC` 对公账户 / `PRIVATE` 私人账户，未指定默认 `PUBLIC`。
- 枚举（`supplier_type` / `file_type` / `account_type` / `status`）由 `/supplier/web-options` 与 `/supplier-category/web-options` 下发，前端只做展示映射，不作为唯一真源。

### 5. 聚合写入、装配与审计

- 联系人 / 银行账户 / 附件随主表 upsert 全量维护：`null` 表示不改、空列表表示清空；唯一键异常与并发冲突统一翻译为业务错误，不暴露数据库异常。
- 主联系人 / 默认账户用 `feature` 位表达（与 `md_material_barcode.feature` 的 `PRIMARY` 写法一致），每供应商最多一条由服务层保证；MySQL 无部分唯一索引，这是已知代价。
- `detail` 默认装配联系人 / 银行账户 / 附件；`list` / `page` 默认不装配，按需传 `needContacts` / `needBanks` / `needAttachments`。变更日志只在 `needLogs = true` 时装配。所有从表批量查询 `.last("limit 10000")` 且先经主表确认归属。
- `md_supplier_log` 只在**实际发生变更**时追加：`action = CREATE | UPDATE`，`changed_fields` 由前后快照 diff 得出并包含 `contacts` / `banks` / `attachments` 这类从表键。快照为完整供应商 DTO，但 `taxNo`、联系人 `phone` / `email`、银行账户 `accountNo` 必须先按 `MaskType` 掩码再序列化，日志表不存这些明文。
- 日志不提供独立查询接口，也不替代集成事件：它用于治理审计与排障，跨系统变更通知另开 ADR。

### 6. 写入校验与检索

- `name` 必填（去除首尾空格后非空）；`supplier_type` / `status` / `file_type` / `account_type` 非法值由后端枚举反序列化拦截。
- 供应商只能引用同一租户且 `ENABLE` 的分类；`category_id` 可为空，表示未分类。
- 联系人 `phone` / `email` 用 `@EncryptField`（`MOBILE` / `EMAIL`）加密，银行账户 `account_no` 用 `@EncryptField(maskType = MaskType.BANK_CARD)` 加密；加密列只支持等值 / IN 查询，不支持 LIKE，因此不纳入 `keyword` 检索。
- `POST /supplier/page|list` 支持：`keyword` 匹配 `code` / `name` / `short_name`（OR），`codeLike` 前缀 / 模糊匹配，`taxNo` 精确匹配，`supplierType` / `categoryId` / `status` 等值过滤；默认按 `id DESC` 排序。
- 分类字典独立维护 `/supplier-category/page|list|tree|upsert`，`keyword` 匹配 `code` / `name`；`tree` 遵循 `AGENT.md` §7.2 的 `TreeReq.rootId + direction` 约定，按 `id_path` 取祖先 / 子孙，节点 DTO 继承 `SupplierCategoryDTO`。不提供独立 `stat` 接口。

### 7. 不做的事

- 不建供应商-物料关系、采购价目表、付款条件、资质/有效期管理及其到期提醒任务。
- 不与采购单、收货、结算、质量、ECS 物流域做映射、事件或 API 集成。
- 不迁移 `tms_supplier`，不改动 `tms_express_order.supplier_id` 的含义。
- 不引入行政区划编码 / 组织 / 门店作为供应商字段或隔离维度。
- 不提供联系人 / 银行账户 / 附件 / 日志的独立增删改查接口，也不把多租户共享分类、分类属性继承 / 子树汇总纳入本期。

## 表设计

以下 DDL 作为全新环境 `zz-server-mdm` 的建表基线；服务未发布前直接维护进 `io-zz-be/zz-server-mdm/server/src/test/resources/mysql/mdm.sql`，不另写存量迁移语句。标有「加密存储」的列在实体上必须配 `@EncryptField`，不要再加 `@TableField(typeHandler = ...)`。

```sql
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
    `modifier`    varchar(64)    null comment '更新者',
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
```

## 后果

### 正面

- 6 张表覆盖供应商身份、多联系人、多对公账户、附件、分类字典与审计日志，模型一次成型，避免后续靠 `ext` JSON 承担结构化关联查询；分类字典按树建模，层级展示与祖先/子孙查询可直接走 `id_path`，与物料分类口径一致。
- 主表与分类字典隔离、从表靠 `supplier_id` 间接隔离，口径与 `zz-persistence.mdc` 及 `ADR-0004` 的越权防护规则一致。
- 聚合乐观锁把「子表全量覆盖」的并发风险收敛到版本冲突上；变更日志与敏感字段掩码让治理审计可用且不引入明文扩散。

### 代价与注意

- 表名前缀统一为 `md_`，与物料 / 区划主档一致；`mdm` 仅作为服务名、根包与 URL 前缀出现，不进入表名，无需维护前缀例外。
- 6 张表加聚合装配 / 版本 / 日志使首期实现量明显高于单表方案；从表不提供独立接口，所有入口都必须经主表校验归属。
- 主联系人 / 默认账户唯一由服务层保证，MySQL 无部分唯一索引；并发下理论上可能出现两条标记，需通过版本冲突尽量收敛。
- 分类树需额外维护 `parent_id` / `id_path`，移动节点必须同步重写子树路径并做租户内校验，写入约束高于平铺字典；本期不提供属性继承 / 子树汇总，层级带来的消费方仍待后续 ADR 明确。
- 敏感字段加密后只支持等值 / IN 查询，`keyword` 不能覆盖电话、邮箱与银行账号；密文列长度已按约 2 倍预留，修改明文列宽时必须同步评估。
- 日志快照中的敏感字段被掩码，无法用于按原值追溯；如需明文审计需另开 ADR 设计受控访问方案。
- 创建依赖 infra 发号器：`MD_SUPPLIER` / `MD_SUPPLIER_CATEGORY` 场景未配置或 infra 不可用时创建接口直接失败，这是显式失败而非降级。
- `MdmSceneCode` 仍位于 `io.zz.mdm.material` 包内，供应商场景加入后包名与职责不完全匹配；重构到公共包需另开 ADR。
