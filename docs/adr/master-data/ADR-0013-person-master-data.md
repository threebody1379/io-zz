# ADR-0013 人员主数据：`md_person.id` 为统一人员身份，账号与工作流只引用不复制

- 状态：已接受
- 日期：2026-11-27
- 归属：`docs/adr/master-data/`
- 前置：`ADR-0012` 确立 `md_org` / `md_post` 身份空间；本 ADR 补记人员从 IAM 账号域拆出、Flow / Ticket 统一按人员 ID 寻址的既成决策
- 性质：追溯性 ADR，固化已落地实现，不是待实施提案

## 背景

1. 原 IAM 账号本体同时承载账号与人员基本信息，同一人在多系统里出现多份姓名、手机号、证件号。主数据拆分后，`md_person` 统一维护人员基本身份，IAM 账号只保留 `domain_type` / `domain_id`（EMPLOYEE 时 `domain_id = md_person.id`）及登录所需字段。
2. Flow 与 Ticket 的审批人、处理人、申请人也统一使用 `md_person.id`；登录时 IAM 通过 `PersonApi` 取人员及其组织、岗位，计算数据范围 `allowOrgIds`。人员 ID 由此成为跨 IAM / Flow / Ticket 的统一身份。
3. `docs/adr/master-data/` 已有物料、区划、供应商、客户、合同等 ADR，唯独人员主数据没有独立决策记录；`docs/` 下检索 `md_person` 无命中。本 ADR 补齐身份、敏感字段、关联表与集成边界。
4. 一人可挂多个组织、多个岗位，关联数据不复制进人员主表；ECS 会员 `member` 独立存在，不引用 `md_person`。两种身份的边界需要显式记录，避免后续把会员误当人员主数据。

## 决策

### 1. 归属与边界

- 人员归 `zz-server-mdm` 的 `io.zz.mdm.person` 包，服务内路径 `/person/**`，网关 `/mdm/**`，前端代理 `/api/mdm/**`；前端 API `api/mdm/person.ts`，页面 `views/mdm/person/person/`，菜单「主数据 > 人员 > 人员主档」（C 菜单 path 即页面目录）。
- `md_person` 只存身份基本信息与敏感身份字段，**不存 `account_id`、不创建登录账号、不存头像**。头像归 IAM 账号表 `iam_account.avatar`；账号、密码、角色、应用、登录态全部归 IAM。
- `PersonApi` 面向 IAM / Flow 暴露 `list` 与 `upsert`，只声明调用方需要的字段（含按 `priority` 升序装配的 `orgs` / `posts`）；证件号、手机号、邮箱等敏感字段**不进入契约**。`PersonApi.upsert` 当前无生产调用点，保留契约。
- Flow / Ticket 侧：审批人、处理人、申请人统一 `md_person.id`，经 `PersonResolver` / `TicketPersonResolver` 把账号 `domainId` 解析为人员 ID；账号 ID 到人员 ID 的转换只在 `DomainType.EMPLOYEE` 且 `domainId != null` 时发生。

### 2. 对象清单

| 对象 | 表 | 基类 | 关键约束 |
| --- | --- | --- | --- |
| 人员主档 | `md_person` | `UpsertTenantEntity` | `code`（工号）租户内唯一且创建后不可变，缺省走 `MD_PERSON` 发号；`gender = MALE / FEMALE / OTHER`、`id_type = ID_CARD / PASSPORT / OTHER`；`mobile` / `email` / `id_no` 加密存储；`status` 启停 |
| 人员-组织关联 | `md_person_org` | `UpsertEntity` | 纯关联表，无 `tenant_id`，靠 `person_id` 间接隔离；物理删除、不设 `status`；`uk(person_id, org_id)`，`priority` 升序 |
| 人员-岗位关联 | `md_person_post` | `UpsertEntity` | 同上；`uk(person_id, post_id)`，`priority` 升序 |

三张表均无 `version` 乐观锁列，更新走 `updateById` + `updateNullFields` 部分更新。DDL 真源是 `mdm.sql`（人员域自 L655 起），字段变更随基线 DDL 走。

### 3. 身份、隔离与敏感字段

- `iam_account.domain_id = md_person.id`（EMPLOYEE）；登录时 `EmployeeDomainLoader` 以 `domainId` 调 `PersonApi.list`，姓名写入 `context.nickName`，组织取 `person.orgs` 第一个作为 `orgId` / `orgName`，岗位虽在 `PersonVO` 中返回但**不写入登录 `domainData`**；角色与数据范围仍由 IAM 账号域提供。
- `tenant_id` 注入与审计列同其它主档；主表 `uk(tenant_id, code)`，关联表无 `tenant_id`，所有反查先经主表确认归属，避免跨租户挂接。登录解析时额外校验 `ZzContext.domainId` 与操作账号一致，防止代操作串号。
- `mobile` / `email` / `id_no` 用 `@EncryptField`（`MOBILE` / `EMAIL` / `ID_CARD`）确定性加密：只支持 `=` / `IN` 等值检索，**不支持 LIKE，不纳入 `keyword`**；`keyword` 仅匹配 `code` / `name`。密文列长度按明文约 2 倍预留，修改明文列宽时需同步评估。
- 新增默认值：`gender = OTHER`、`id_type = ID_CARD`、`status = ENABLE`；空白可选值归一化为 `NULL`，编辑时通过 `updateNullFields`（`birthday` / `mobile` / `email` / `idNo` / `remark`）显式置空。`code` 更新时强制回填库中值，创建后不可变。
- 组织 / 岗位关联随人员 upsert **全量覆盖**（`null` 不改、空列表清空、有值删旧插新并按入参顺序写 `priority`），引用对象必须存在且 `ENABLE`；不提供关联表独立接口。

### 4. 资料自助更新

- `PersonProfileService` 按 Action 分发，提供 `ENSURE`（预校验，不落库）与 `PROCESS`（执行）两种模式，Action 包括 `UPDATE_BASIC` / `UPDATE_MOBILE` / `UPDATE_EMAIL` / `UPDATE_ID_NO` / `UPDATE_ORG` / `UPDATE_POST`。
- 与 IAM `AccountProfileProcessor` 同构，但人员主档由管理端维护，`ENSURE` **不发送验证码**；手机号 / 邮箱 / 证件号更新只做格式校验与显式置空，不走登录态挑战。
- 基本更新不改 `code`；生日不晚于今天，状态须为 `ENABLE / DISABLE`。

### 5. 事件与集成边界

- 人员变更发 `PERSON_UPSERTED`（`mdm-person-upserted`），仅 `isChanged` 时发送，载荷 `newValue` / `oldValue` / `operator` 为装配后的 `PersonDTO`（含 `orgs` / `posts`）。mdm 本地 handler 只记录日志且消费必须幂等。
- Flow 通过 `MdmEventCode` 订阅 `PERSON_UPSERTED`，按事件头 `TENANT_ID` 切上下文，对最多 1000 条 RUNNING 实例做待办表与引擎身份链接的**定点对齐**；不重新求值已生成任务的审批人表达式，不自动换人。
- Flow 工作组（`flow_work_group` / `flow_work_group_member`）归 Flow 自维护，但成员字段 `person_id` 语义是 `md_person.id`（DDL 与运行期代码一致；`WorkGroupMember.java` 注释写 `iam_account.id` 属陈旧注释）。本域不接管工作组。
- ECS 会员 `member` 独立，关联的是 IAM 用户账号 `user_id`（0 表示未关联），不引用 `md_person`；会员分类 `member_category`、地址、发票抬头均不纳入本域。人员变更不触发会员资料同步。

### 6. 不做的事

- 不创建登录账号、不存账号密码、不管理角色与资源权限；头像留在 `iam_account.avatar`。
- 不把敏感身份字段放进 `PersonApi` 契约或变更日志明文快照；不提供按手机号 / 邮箱 / 证件号模糊搜索。
- 不在 `md_person` 上做 `allowOrgIds` 数据权限过滤——数据范围是 IAM 登录域产物，主数据接口只按 `tenant_id` 隔离。
- 不因人员禁用自动停用 IAM 账号；当前登录链路只校验 app / account 状态，不校验 `md_person.status`（已知留白）。
- 不迁移或改写 Flow 工作组、ECS 会员；不把「人员类型」建成 `md_person` 字段（`DomainType.EMPLOYEE` 是账号领域类型）。

## 后果

### 正面

- IAM、Flow、Ticket 共用 `md_person.id`，审批 / 处理 / 申请人不再依赖账号 ID 或自由文本，登录姓名与组织也来自同一真源。
- 敏感身份字段加密落库且不外泄到 Feign 契约，满足等值核验场景（如按手机号查人）又不扩大明文扩散面。
- 组织 / 岗位以纯关联表表达，一人多岗无需复制主档字段；`priority` 给出稳定展示顺序。

### 代价与注意

- 无乐观锁：多端并发更新人员或关联表时按「后写覆盖」收敛，不提供冲突提示。
- 三处注释与实现不一致需在使用中留意：`Person.java` / `mdm.sql` 注释称人员含头像（实际无 `avatar`）；`WorkGroupMember.java` 注释称成员是账号 ID（实际是人员 ID）；`PersonApi.ListReq.keyword` 注释略宽（服务端只在 `code` / `name` 上 like）。
- 登录不校验 `md_person.status`：人员主档被禁用后，已有账号仍可登录，需由 IAM 侧停用账号才能阻断。
- 加密字段只能等值检索，`keyword` 覆盖不到手机号 / 邮箱 / 证件号；确定性密文会泄露「两行是否相同」这一信息。
- 事件只做定点待办对齐，组织 / 岗位 / 人员调整不会自动替换已生成审批任务的处理人；如需重算须另开 ADR。
- `PersonApi.upsert` 契约无消费方，局部更新只通过 `PersonProfileService` 的内部 HTTP 入口暴露；外部集成需另开契约设计。
