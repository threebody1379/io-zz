# ADR-0012 组织与岗位主数据：iam 下线自建组织，统一使用 `md_org.id` 身份空间

- 状态：已接受
- 日期：2026-11-27
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0011` 以 `md_org.org_type = COMPANY` 作为合同甲方；本 ADR 补记组织架构从 IAM 迁入主数据的既成决策
- 性质：追溯性 ADR，固化已落地实现，不是待实施提案

## 背景

1. 原 IAM 域自建 `iam_org` / `iam_post`，账号、角色数据范围（`data_scope_org_ids`）与各业务表的 `org_id` 都引用 IAM 的组织 ID。组织架构因此只有账号域内的局部身份，跨业务线（Flow 审批、合同甲方、业务数据权限）没有统一真源。
2. 迁移已经完成：`zz-server-iam` 的建表基线 `iam.sql:3` 明确「组织部门已统一由主数据 `md_org` 维护，账号只存 `domain_type + domain_id`；本库不再建 `iam_org`」；全库检索没有 `iam_post` 建表语句。`mdm.sql:576`、`io.zz.mdm.org` 包注释、`OrgBeanConverter` 注释、`zz-server-iam/README.md` 均记录同一结论。
3. 该结论目前只散落在 DDL 头注释、实体注释与 README 中，`docs/adr/` 下没有组织或岗位的独立决策记录。本 ADR 补齐归属、身份、隔离与集成边界，后续修改须走新增 ADR 取代。
4. 组织当前承担三个跨系统角色：IAM 登录数据范围 `allowOrgIds` 的计算依据、Flow 审批人表达式（部门主管 / 逐级主管）的解析依据、合同甲方的唯一候选来源。因此「`md_org.id` 是唯一组织 ID 空间」需要作为长期约定固化。

## 决策

### 1. 归属与边界

- 组织与岗位归 `zz-server-mdm` 的 `io.zz.mdm.org` 包，服务内路径 `/org/**`、`/post/**`，网关 `/mdm/**`，前端代理 `/api/mdm/**`；前端 API `api/mdm/org.ts`，页面 `views/mdm/org/org/` 与 `views/mdm/org/post/`，菜单「主数据 > 组织架构 > 组织主档 / 岗位主档」（C 菜单 path 即页面目录）。
- IAM 不再建 `iam_org` / `iam_post`；账号只存 `domain_type` / `domain_id`（EMPLOYEE 时 `domain_id = md_person.id`），角色数据范围只存 `data_scope_org_ids` 引用 `md_org.id`。登录流水线通过 `PersonApi` 取人员及其组织、通过 `MdmOrgApi` 计算数据范围，不再写账号本体。
- `md_org.id`、IAM 数据范围 `allowOrgIds`、各业务表的 `org_id` 使用同一 ID 空间；`MdmOrgApi` 对外承诺 `list` / `tree` / `upsert`，供 IAM 与 Flow 调用。
- 部门主管（`md_org.leader_id`）只保存账号 ID，不在本域装配用户信息；`needLeader = true` 时经 IAM `AccountApi.list` 批量回填。用户头像、账号、角色、登录态始终归 IAM，不因组织迁入而反向落入 mdm。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 组织主档 | `md_org` | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变，**由调用方显式传入**（本域不配置发号场景）；`org_type = COMPANY / DEPARTMENT`（默认 `DEPARTMENT`）；`parent_id` + `id_path` 树形；`leader_id` 仅存账号 ID；`status` 启停 |
| 岗位主档 | `md_post` | `UpsertTenantEntity` | `code` 租户内唯一且创建后不可变（显式传入）；`category_id` 指向 `md_category(id, type = POST)`；岗位本身**不建树**；`status` 启停 |
| 组织-岗位关联 | `md_org_post` | `UpsertEntity` | 纯关联表，无 `tenant_id`，靠 `org_id` / `post_id` 间接隔离；物理删除、不设 `status`；`uk(org_id, post_id)` |

三张表均无 `version` 乐观锁列、无 `@EncryptField` 加密列；`mobile` / `email` / `address` 为明文。DDL 真源是 `io-zz-be/zz-server-mdm/server/src/test/resources/mysql/mdm.sql`（组织域自 L576 起），字段增删改随基线 DDL 走，不在本 ADR 复述。

### 3. 身份、隔离与树约束

- `tenant_id` 由 `TenantHandler` / `DataIsolationContext` 注入，审计列由后端从 `WebOperator` 注入，请求体禁止传入；内部服务调用无登录上下文时，`OrgController.UpsertReq.toReq` 显式透传 `tenantId` / `creatorId` / `creator`。
- 组织主档只受租户隔离，不受 `OrgDataIsolationHandler` 的业务数据范围过滤——该处理器只识别实体含 `org_id` 字段的表，`md_org` / `md_post` 自身没有 `org_id`。
- `parent_id` 根节点为 `NULL`；上级组织必须存在且 `ENABLE`，**创建后不可修改**。`id_path` 为分号包裹、含自身的祖先链（如 `;1;2;`），由服务层按 `parentPath + id + ";"` 维护，长度上限 512（`parentPath.length() + 22 <= 512`），超限报「组织层级过深」。`/org/tree` 的 ASCENDANT 走 `TreeUtils.pathToIds(idPath)`，DESCENDANTS 走 `like ';rootId;'` + limit 10000。
- 岗位分类复用 `md_category(type = POST)`：分类必须存在、`type = POST` 且 `ENABLE`；岗位挂接组织时岗位本身也必须 `ENABLE`。岗位-组织关联随组织 upsert **全量覆盖**（`postIds == null` 不改、空列表清空、有值删旧插新并按入参顺序写 `priority`），不提供独立增删改查接口。
- 与其它主档不同，`org` / `post` **没有「被引用时禁止禁用」的服务端校验**。约束是单向的：引用方（上级组织、岗位、岗位分类）必须已启用；被引用对象后续被禁用不级联改写引用方。品牌等主档的禁用保护不适用于本域。

### 4. 装配、事件与边界

- `/org/detail` 默认 `needPosts = true`；`needLeader` 时按 `leader_id` 批量调 `AccountApi` 回填主管账号信息。`needLeader` 只在装配层发生，不改变 `md_org` 存储。
- 组织变更发 `ORG_UPSERTED`、岗位变更发 `POST_UPSERTED`，均只在 `isChanged` 时发送，载荷为 `newValue` / `oldValue` / `operator`。mdm 本地 handler 当前只记录日志且消费必须幂等。
- Flow 跨服务订阅 `mdm-org-upserted` / `mdm-post-upserted`（`MdmEventCode` 覆写 `getServerName() = "mdm-server"`），按事件头 `TENANT_ID` 切上下文，对 RUNNING 实例做待办表与引擎身份链接的**定点对齐**；不会重新求值已生成审批表达式，也不改写 `iam` 组织数据。
- `PostApi` 已暴露 `list(codes)` 契约供按岗位编码回显，但当前全库无生产调用点；岗位信息实际随 `PersonApi.PersonVO.posts` 在登录 / 审批解析时带出。契约保留，不为此新增消费方。

### 5. 不做的事

- 不恢复 `iam_org` / `iam_post`，不在 IAM 账号表写组织名称或岗位快照。
- 不把 `leader_id` 解析成人员主数据对象；部门主管的身份语义是「账号」，由 IAM 提供。
- 不把组织或岗位作为租户隔离维度；`store_id` 也不进入本域身份。
- 不提供组组织/岗位的独立事件消费写回，不在本 ADR 定义 Flow 的审批表达式重算规则。
- 不把 ECS 会员的组织快照（`member.org_id` / `org_name`）纳入本域治理；其字段只是展示快照，不建外键约束。

## 后果

### 正面

- 组织 ID、数据范围 `allowOrgIds`、业务表 `org_id`、Flow 审批的组织树、合同甲方共用一套身份，避免跨系统组织编码漂移。
- IAM 回归账号 / 角色 / 菜单 / 登录职责；`iam.sql` 与 `iam-data.sql` 只保留角色 `data_scope_org_ids` 引用，迁移动作不留下双写表。
- 部门主管「id 存 mdm、详情由 IAM 装配」的拆分，使组织树不必复制账号敏感信息。

### 代价与注意

- `code` 依赖调用方显式传入（无 `MD_ORG` / `MD_POST` 发号场景），调用方需自带编码生成策略；重复按 `INVALID_PARAMS` 拒绝，`uk(tenant_id, code)` 是最后兜底。
- 三张表无乐观锁，更新走 `updateById` + 显式置空白名单；并发覆盖风险由操作规范约束，不提供 CAS。
- 无「被引用禁止禁用」保护：禁用组织或岗位前需运营自行确认引用方；禁用不级联，已关联数据仍可展示原编码与名称。
- `id_path` 512 长度是硬限制，深层组织无法继续下挂；调整树结构必须同步重写 `id_path`，且上级组织不可改意味着只能新建节点再迁移引用。
- 事件消费只做定点待办对齐，组织/人员调整不会自动更换已生成审批任务的处理人；如需重算须另开 ADR。
- 存在两处文档漂移待清理：`views/system/iam/org/index.vue` 仍以「部门」文案直调 `getMdmOrgTreeApi`；`io-zz-be/README.md` 种子数据段仍列 `iam_post`，而 `iam.sql` 已无该表。
