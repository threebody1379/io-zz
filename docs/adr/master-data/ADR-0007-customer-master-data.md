# ADR-0007 客户主数据：独立主表 + 复用通用从表，不复用 ECS 会员/商户档案

- 状态：提议
- 日期：2026-11-19
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0002` §7 将客户列为物料主数据范围外；`ADR-0006` 确立 foundation 通用从表 / 分类 / 日志的合一口径

## 背景

1. 主数据服务 `zz-server-mdm` 已有物料（`ADR-0002` / `0003` / `0004`）、行政区划（`ADR-0005`）、供应商（`ADR-0006`）三类主档，但客户尚无主数据身份。后续销售、订单、对账等业务若各自维护客户，会出现同一客户多套编码与名称。
2. 仓库内电商域有会员（`member_*` / `MemberAccount`）与商户（`merchant_*`）档案，分别承载买家身份与店铺经营主体，字段与生命周期面向ECS交易场景；按 `docs/adr/master-data/README.md`「电商侧表不作为本目录设计的输入或复用对象」，不能把它们扩张为客户主数据，也不让 mdm 反向依赖 ECS。
3. 客户主数据与供应商同构：都是租户内需要统一编码、身份与生命周期的商业伙伴。因此延续 `ADR-0006` 的聚合模型与主表 + 通用从表口径，表名前缀沿用 `md_`，不引入新风格。
4. 落地按供应商「domain → domain 页面」的分步节奏推进：先定领域模型与建表 DDL，再补齐 service / controller / HTTP 样例 / 前端页面与菜单。领域模型一次定型，避免后续靠 `ext` JSON 承担结构化关联查询。

## 决策

### 1. 归属与边界

- 在 `zz-server-mdm` 新增包 `io.zz.mdm.customer`，主表 `md_customer`。服务内路径 `/customer/**`、网关 `/mdm/customer/**`、前端代理 `/api/mdm/**`、页面目录 `views/mdm/customer/customer/` 与菜单 `/mdm/customer/customer`（C 菜单 path 即页面目录）按 ADR-0006 的同构约定落地。
- 联系人、银行账户、地址、附件复用 foundation 通用表 `md_contact` / `md_bank` / `md_address` / `md_attachment`，分类复用 `md_category`（`type = CUSTOMER`），变更日志复用 `md_log`（`ref_type = CUSTOMER`）。各通用表不为客户新建，仅扩展枚举取值：`RefType.CUSTOMER`、`Category.CategoryType.CUSTOMER`。
- 不修改、不迁移、不复用 ECS 的会员 / 商户档案；不在物料、供应商、行政区划或其他主档上加客户字段；不引入 `org_id` / `store_id` 作为客户身份或隔离维度。
- 跨系统消费只承诺稳定的 `id` / `code`；不发领域事件，也不在本 ADR 内定义 Feign 契约或 SQL 外键。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 客户主表 | `md_customer`（本期新增） | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变；`tax_no` 租户内可空唯一且加密存储；`category_id` → 分类；`status` 启停；`version` 聚合乐观锁 |
| 联系人 | `md_contact`（foundation 通用表） | `UpsertEntity` | `ref_type = CUSTOMER`、`ref_id`；`feature` 位 `PRIMARY` 主联系人，每主档最多一条（service 层保证） |
| 银行账户 | `md_bank`（foundation 通用表） | `UpsertEntity` | `ref_type = CUSTOMER`、`ref_id`；`feature` 位 `DEFAULT` 默认账户，每主档最多一条（service 层保证） |
| 地址 | `md_address`（foundation 通用表） | `UpsertEntity` | `ref_type = CUSTOMER`、`ref_id`；省 / 市 / 区县 / 镇名称与编码 + 详细地址；`feature` 位 `DEFAULT` 默认地址，每主档最多一条（service 层保证） |
| 附件 | `md_attachment`（foundation 通用表） | `UpsertEntity` | `ref_type = CUSTOMER`、`ref_id`；`name` / `file_type` / `url` / `priority`；可物理删除 |
| 客户分类字典 | `md_category`（`type = CUSTOMER`） | `UpsertTenantEntity` | `code` 租户内按 type 唯一；树形 `parent_id` + `id_path`；仅层级归属，不绑定属性 / 不做子树汇总 |
| 变更日志 | `md_log`（foundation 通用表） | `InsertEntity` | append-only；`ref_type = CUSTOMER`、`ref_id` / `action` / `summary` / `old_value` / `new_value`；无 `tenant_id`、无 `modifier*` 列 |

主表与分类字典建 `tenant_id` 并用 `status = ENABLE / DISABLE` 启停、不物理删除；通用从表不建 `tenant_id`，靠 `ref_type = CUSTOMER + ref_id` 间接隔离，随主对象维护或物理删除，不设 `status`。

### 3. 身份、隔离与并发

- 主表与分类字典的 `tenant_id` 由 `TenantHandler` / `DataIsolationContext` 注入，审计列由后端从 `WebOperator` 注入，请求体禁止传入。通用从表被 `TenantHandler` 跳过后，任何以从表为入口的查询都必须先用主表确认归属；本期不提供从表独立接口。
- 主表 `code`：缺省由发号器生成；允许显式传入以支持历史导入；唯一性由 `uk(tenant_id, code)` 保证，重复按 `INVALID_PARAMS` 拒绝，创建后不可变。
- 主表 `tax_no`：可空，service 层把空串规范化为 `NULL` 后落库；`uk(tenant_id, tax_no)` 只约束非空值（MySQL 允许多个 `NULL`）。该列用 `@EncryptField(maskType = MaskType.TAXPAYER_NO)` 加密存储，确定性密文仍支持等值唯一约束，密文列按明文约 2 倍预留。
- 主表 `version int unsigned`：因为通用从表与主表一起提交聚合，更新时先抢占版本（`where id = ? and version = ?`），影响 0 行直接返回「已被他人修改，请刷新后重试」，在写从表之前拦截；仅改从表也推进版本；列表 / 详情返回 `version`，更新必须回传。未使用 MyBatis-Plus `@Version` 插件。
- 客户分类字典被启用的客户引用时禁止禁用，禁用不做子树级联；客户禁用不做从表级联状态更新，只在查询侧过滤可选性。

### 4. 编码与枚举

- 发号场景直接写在实体常量 `Customer.SEQNO_SCENE`（与 `Supplier.SEQNO_SCENE` 一致，不使用已删除的 `MdmSceneCode`）。
- infra 侧 `seqno_scene` 需配置：`MD_CUSTOMER` → `pattern = MDCU${seq:6}`；`MD_CUSTOMER_CATEGORY` → `pattern = MDCUC${seq:6}`；两者 `owner = ["mdm-server"]`、`reset_type = NONE`。未配置或取号失败时创建接口显式失败，不降级为雪花 ID 或伪造编码。
- `customer_type`：`ENTERPRISE` 企业客户 / `INDIVIDUAL` 个人客户 / `GOVERNMENT` 政府机构 / `OTHER` 其他，未指定默认 `ENTERPRISE`。
- 枚举（`customer_type` / `status` 等）由 `/customer/web-options` 与 `/category/web-options` 下发，前端只做展示映射，不作为唯一真源。

### 5. 写入校验、装配与审计

- `name` 必填（去除首尾空格后非空）；`customer_type` / `status` 非法值由后端枚举反序列化拦截。
- 客户只能引用同一租户且 `ENABLE` 的分类；`category_id` 可为空，表示未分类。
- 联系人 `phone` / `email` 用 `@EncryptField`（`MOBILE` / `EMAIL`）加密，银行账户 `account_no` 用 `@EncryptField(maskType = MaskType.BANK_CARD)` 加密，地址 `contact_phone` 用 `@EncryptField(maskType = MaskType.MOBILE)` 加密；加密列只支持等值 / IN 查询，不支持 LIKE，不纳入 `keyword` 检索。
- 通用从表随主表 upsert 全量维护：写入固定回填 `ref_type = CUSTOMER`、`ref_id = customer.id`；`null` 表示不改、空列表表示清空；唯一键异常与并发冲突统一翻译为业务错误。主联系人 / 默认账户 / 默认地址由 `feature` 位表达，每主档最多一条由 service 层保证。
- `detail` 默认装配联系人 / 银行账户 / 地址 / 附件；`list` / `page` 默认不装配，按需传开关。变更日志只在 `needLogs = true` 时装配，且只在**实际发生变更**时追加（`action = CREATE | UPDATE`，`summary` 由前后快照 diff 得出）。快照中的 `taxNo`、联系人 `phone` / `email`、银行账户 `accountNo`、地址 `contactPhone` 必须先按 `MaskType` 掩码再序列化，日志表不存这些明文。
- `POST /customer/page|list` 检索支持：`keyword` 匹配 `code` / `name` / `short_name`（OR），`codeLike` 前缀 / 模糊匹配，`taxNo` 精确匹配，`customerType` / `categoryId` / `status` 等值过滤；默认按 `id DESC` 排序。

### 6. 不做的事

- 不建客户-物料关系、客户价目表、信用额度、账期、资质/有效期管理及其到期提醒任务。
- 不与销售订单、对账、结算、ECS 会员 / 商户做映射、事件或 API 集成。
- 不迁移 ECS 会员 / 商户档案，不改变其字段含义。
- 不引入行政区划编码 / 组织 / 门店作为客户主表字段或隔离维度；省 / 市 / 区县 / 乡镇编码仅作为地址子表的展示与选择数据（来自 `/region`），不参与租户隔离或客户过滤。
- 不提供联系人 / 银行账户 / 地址 / 附件 / 日志的独立增删改查接口，不绑定属性到分类。

## 表设计

以下 DDL 已作为全新环境 `zz-server-mdm` 的建表基线维护进 `io-zz-be/zz-server-mdm/server/src/test/resources/mysql/mdm.sql`；服务未发布前不另写存量迁移语句。通用从表与分类字典沿用 foundation 通用表，DDL 不再重复。

```sql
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
```

## 后果

### 正面

- 客户主数据获得独立身份与统一编码，与供应商同构复用 foundation 通用从表 / 分类 / 日志，模型一次成型、避免靠 `ext` JSON 承担结构化关联。
- 隔离、启停、乐观锁、加密、日志掩码口径与 `ADR-0006` 完全一致，service / 前端直接套用供应商实现。
- 领域层先行让数据模型与 DDL 先稳定，再补齐 service / 页面，节奏与供应商一致、评审面更小。

### 代价与注意

- 主联系人 / 默认账户 / 默认地址唯一由 service 层保证，MySQL 无部分唯一索引；并发下需靠版本冲突收敛。
- 分类与客户共用 `md_category` 后，所有查询 / 发号 / 引用校验必须带 `type = CUSTOMER`，漏条件会串到物料 / 供应商分类。
- `tax_no` 加密后只支持等值 / IN 查询，`keyword` 不覆盖税号；密文列长度按约 2 倍预留，修改明文列宽时需同步评估。
- 创建依赖 infra 发号器：`MD_CUSTOMER` / `MD_CUSTOMER_CATEGORY` 场景未配置或 infra 不可用时创建接口直接失败，这是显式失败而非降级。
