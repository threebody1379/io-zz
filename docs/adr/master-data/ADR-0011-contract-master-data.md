# ADR-0011 合同主数据：甲方为公司组织，乙方为供应商或客户

- 状态：提议
- 日期：2026-11-26
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0006` / `ADR-0007` 确立供应商、客户主档与 foundation 通用从表口径；组织主数据（`md_org`，`org_type = COMPANY`）已在同一服务内

## 背景

1. 主数据服务 `zz-server-mdm` 已有组织、供应商、客户等主档，但合同尚无统一身份。若由采购、销售等系统各自维护合同，会出现同一合同多套编码与名称、甲乙双方指向不一致的问题。
2. 业务口径明确：合同甲方必须是 `md_org` 中 `org_type = COMPANY` 的组织，乙方只能是供应商主档（`md_supplier`）或客户主档（`md_customer`）之一。甲方不使用部门组织，也不使用门店；乙方不允许自由文本或跨租户引用。
3. 供应商 / 客户主数据已在 ADR-0006 / ADR-0007 中明确“不把 `org_id` 作为身份或隔离维度”。合同是**引用**这些主档的独立主数据，不反向修改供应商、客户或组织表，也不承担交易单据、审批流程职责。
4. 表名前缀沿用主数据域既有的 `md_`；通用从表与日志复用 foundation，避免为合同再建一套联系人 / 附件 / 日志表。

## 决策

### 1. 归属与边界

- 在 `zz-server-mdm` 新增包 `io.zz.mdm.contract`，服务内路径 `/contract/**`、网关 `/mdm/contract/**`、前端代理 `/api/mdm/**`；API 封装 `api/mdm/contract.ts`，页面目录 `views/mdm/contract/contract/` 与菜单 `/mdm/contract/contract`（C 菜单 path 即页面目录）。
- 复用 foundation 通用附件表 `md_attachment`（`ref_type = CONTRACT`）与变更日志 `md_log`（`ref_type = CONTRACT`）；`RefType` 新增 `CONTRACT` 枚举值。合同不建分类字典、联系人、银行账户、地址等从表。
- 甲方引用 `md_org.id`，乙方按 `party_b_type` 引用 `md_supplier.id` 或 `md_customer.id`；只用 ID 建立关联，不加数据库外键，不发领域事件，不在本 ADR 内定义 Feign 契约。列表 / 详情由服务层按 ID 批量回填双方编码与名称。
- 与采购单、销售订单、结算、发票、电子签章、审批流程的映射或集成另开 ADR；本决策只提供合同主档身份与基础信息维护。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 合同主表 | `md_contract`（本期新增） | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变；甲方 / 乙方创建后不可修改；`contract_type` / `contract_nature` 标识类型与性质；`origin_pdf_url` 保存签署原件扫描件；`status` 启停；`version` 聚合乐观锁 |
| 附件 | `md_attachment`（foundation 通用表） | `UpsertEntity` | `ref_type = CONTRACT`、`ref_id`；`name` / `file_type` / `url` / `priority`；可物理删除，随 upsert 全量覆盖 |
| 变更日志 | `md_log`（foundation 通用表） | `InsertEntity` | append-only；`ref_type = CONTRACT`、`ref_id` / `action` / `summary` / `old_value` / `new_value`；无 `tenant_id`、无 `modifier*` 列 |

主表建 `tenant_id` 并用 `status = ENABLE / DISABLE` 启停、不物理删除；附件与日志不建 `tenant_id`，靠 `ref_type = CONTRACT + ref_id` 间接隔离，不提供独立接口。

### 3. 身份、隔离与校验

- `tenant_id` 由 `TenantHandler` / `DataIsolationContext` 注入，审计列由后端从 `WebOperator` 注入，请求体禁止传入。所有被引用的组织 / 供应商 / 客户查询同样按租户隔离，不允许跨租户挂接。
- `code` 缺省由 infra 发号器按场景 `MD_CONTRACT` 生成（`pattern = MDCT${seq:6}`、`owner = ["mdm-server"]`、`reset_type = NONE`），允许显式传入以支持历史导入；唯一性由 `uk(tenant_id, code)` 保证，重复按 `INVALID_PARAMS` 拒绝。
- 创建时校验：甲方组织存在、`org_type = COMPANY` 且 `status = ENABLE`；乙方按类型找到对应主档且 `status = ENABLE`，否则拒绝。更新时甲乙双方字段不可变更（传入不同值直接报 `INVALID_PARAMS`），原主档后续被禁用不级联禁用合同，查询侧照常展示其编码与名称。
- `version int unsigned`：主表字段或附件变更都先抢占版本（`where id = ? and version = ?`），影响 0 行直接返回“已被他人修改，请刷新后重试”，在写附件之前拦截；仅改附件也推进版本；列表 / 详情返回 `version`，更新必须回传。未使用 MyBatis-Plus `@Version` 插件。
- `sign_date` / `start_date` / `end_date` / `amount` / `remark` / `origin_pdf_url` 可空，清空通过 `updateNullFields` 声明实体属性名；`end_date` 不得早于 `start_date`，`amount` 不得为负数；`name` 去除首尾空格后必填。
- `origin_pdf_url` 是合同签署原件的扫描件地址，与可多份的普通附件分开维护；非空时必须指向 `.pdf` 资源（URL 查询串 / 片段允许跟在 `.pdf` 后），长度不超过 512 字符。后端只校验地址形态，文件本身的上传 / 鉴权由 OSS 承担。

### 4. 枚举与字典

- `party_b_type`：`SUPPLIER` 供应商 / `CUSTOMER` 客户，未指定时创建接口拒绝（不允许默认乙方）。
- `contract_type`（合同类型）：`PURCHASE` 采购合同 / `SALE` 销售合同 / `SERVICE` 服务合同 / `OTHER` 其他，未指定默认 `OTHER`。
- `contract_nature`（合同性质）：`MASTER` 主合同 / `SUPPLEMENT` 补充协议 / `FRAMEWORK` 框架协议 / `OTHER` 其他，未指定默认 `MASTER`。补充协议不自动回指原合同，关联关系另开 ADR。
- 附件 `file_type` 沿用 foundation `Attachment.FileTypeEnum`（`IMAGE` / `VIDEO` / `DOC` / `OTHER`，缺省 `IMAGE`）。
- 枚举由 `/contract/web-options` 下发 `partyBTypes` / `contractTypes` / `natures` / `fileTypes` / `statuses`，前端只做展示映射；甲方候选项由前端调 `/org/list?orgType=COMPANY` 加载，服务端仍做权威校验。

### 5. 装配、写入与审计

- 附件随主表 upsert 全量维护：写入固定回填 `ref_type = CONTRACT`、`ref_id = contract.id`；`null` 不改、空列表清空、传入列表即最终集合；子表 ID 越权与唯一键异常统一翻译为业务错误。
- `detail` 默认装配附件，`needLogs = true` 时装配变更日志（倒序、最多 10000 条）；`list` / `page` 默认不装配附件与日志，按需传开关。甲方编码 / 名称与乙方编码 / 名称在 `list` / `page` / `detail` 中始终批量装配，禁止循环查库。
- `md_log` 只在**实际发生变更**时追加：`action = CREATE | UPDATE`，`summary` 由前后快照 diff 得出（忽略技术字段）。合同主表无加密 / 敏感字段，日志快照不存明文凭据。
- `POST /contract/page|list` 支持 `keyword` 匹配 `code` / `name`（OR），`codeLike` 模糊，`contractType` / `contractNature` / `partyAOrgId` / `partyBType` / `partyBId` / `status` 等值过滤；默认按 `id DESC`，`list` 默认上限 200。

### 6. 不做的事

- 不建合同条款 / 明细行、价目表、结算与付款条件、发票、履约跟踪及到期提醒任务。
- 不提供合同审批、签署、归档工作流，不与 flow / ECS / WMS 做映射、事件或 API 集成。
- 不把组织（甲方）、供应商 / 客户（乙方）作为合同隔离维度，也不引入 `store_id` 作为身份或隔离维度。
- 不迁移既有业务系统中的合同数据；历史导入只通过显式传入 `code` 的 upsert 完成。
- 不提供附件 / 日志的独立增删改查接口；不把分类字典绑定到合同。

## 表设计

DDL 已维护进 `io-zz-be/zz-server-mdm/server/src/test/resources/mysql/mdm.sql`（全新环境建表基线）。这是新增表，全新环境直接执行 `CREATE TABLE`；若已在本次未发布周期内建过初版 `md_contract`，存量库需补列：

```sql
ALTER TABLE `md_contract`
    ADD COLUMN `contract_type`   varchar(16)   not null default 'OTHER'  comment '合同类型：PURCHASE 采购 / SALE 销售 / SERVICE 服务 / OTHER 其他' AFTER `name`,
    ADD COLUMN `contract_nature` varchar(16)   not null default 'MASTER' comment '合同性质：MASTER 主合同 / SUPPLEMENT 补充协议 / FRAMEWORK 框架协议 / OTHER 其他' AFTER `contract_type`,
    ADD COLUMN `origin_pdf_url`  varchar(512)  null default null comment '原始PDF访问地址（签署原件扫描件）' AFTER `contract_nature`,
    ADD KEY `idx_md_contract_tenant_type_nature` (`tenant_id`, `contract_type`, `contract_nature`);
```

附件与日志复用通用表，DDL 不再重复。

```sql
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
```

## 后果

### 正面

- 合同获得租户内统一编码与生命周期，甲乙双方指向唯一真源（组织 / 供应商 / 客户主档），避免自由文本导致的口径漂移。
- 复用 foundation 通用附件与日志，隔离、乐观锁、显式置空、审计口径与供应商 / 客户完全一致，前端可直接套用既有页面范式。
- 甲乙双方不可变降低了历史合同被误改方的风险；引用校验在服务端完成，前端候选项仅作辅助。

### 代价与注意

- 创建合同依赖三类主档均已存在且启用；甲方被误禁用后新建合同会失败，已有合同不受影响。
- 乙方 ID 分属两张主表，查询装配必须带 `party_b_type`，否则同名 ID 会串到另一类主档。
- 合同无分类与从属子表，后续若要加条款 / 附件资质等结构化信息，需另开 ADR，避免把 `ext` JSON 当业务真源。
- 发号场景 `MD_CONTRACT` 未配置或 infra 不可用时创建接口显式失败，不降级为雪花 ID 或伪造编码；`MDCT` 前缀避免与物料分类 `MDC` 冲突。
