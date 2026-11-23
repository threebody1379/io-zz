# 流程引擎服务（flow）

基于 [Flowable 8.0.0](https://www.flowable.com/open-source) 的流程引擎模块，提供流程定义、流程实例、任务、历史等 BPM 能力。
模块结构参考 `zz-server-iam`，划分为 `api`（对外 API 约定）与 `server`（Spring Boot 启动入口 + 业务实现）。

## 模块结构

```
zz-server-flow/
├── api/      # 跨服务调用的 HTTP 接口（@HttpExchange）、共享 DTO / 枚举
└── server/   # Spring Boot 应用：Flowable 引擎、Controller、Service 等
```

- 应用名：`flow-server`
- 应用编码：`004`
- 本地端口：`8094`
- 包名：`io.zz.flow`
- 启动类：`io.zz.flow.IoFlowApplication`

## 依赖说明

- `flowable-spring-boot-starter-process`：流程引擎核心（Repository / Runtime / Task / History 等 Service）。
- 复用工程通用支撑库：`web-support-lib`、`cloud-support-lib`、`common-support-lib`。
- **未引入 `dao-support-lib`（MyBatis-Plus）**：Flowable 内部使用独立的 MyBatis `SqlSessionFactory`，
  与 MyBatis-Plus 自动装配的 `sqlSessionFactory` 同名，默认 `allow-bean-definition-overriding=false`
  会导致启动冲突。若后续需要自定义业务表，请为 MyBatis-Plus 单独配置 `SqlSessionFactory`
  （或在 `flowable` 配置中排除其 MyBatis 自动装配后自行接管），不要直接挂 dao-support-lib。

> 兼容性提示：本工程 Spring Boot 为 4.1.0，Flowable 8.0.0 官方对齐的是 Spring Boot 3.x。
> 脚手架已按 8.0.0 接入；若启动期出现 `NoClassDefFoundError` / 自动装配不兼容，
> 需等待 Flowable 发布对齐 Boot 4 的版本，或在 Flowable 侧做适配。

## 本地启动

1. 准备本地 MySQL（见仓库 `PODMAN_ENV.md`），创建数据库：

   ```sql
   CREATE DATABASE zz_flow CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
   ```

2. `application-local.yaml` 已默认指向 `jdbc:mysql://localhost:3306/zz_flow`（账号 `root` / `zz@2026`）。
   Flowable 会在启动时（`flowable.database-schema-update=true`）自动建表（ACT_* 表）。

3. 编译并启动（Maven 多模块，从工程根目录执行）：

   ```bash
   mvn -pl zz-server-flow/server -am package -DskipTests
   java -jar zz-server-flow/server/target/zz-flow-server-*.jar
   # 或用脚本：./run-modules.sh flow
   ```

4. 验证引擎已注入：

   ```bash
   curl -X POST http://127.0.0.1:8094/flow/ping
   ```

## 网关路由

本地开发（`zz-gateway` 的 `application-local.yaml`）已增加：

```yaml
- id: flow-server
  uri: http://127.0.0.1:8094
  predicates:
    - Path=/flow/**
  filters:
    - StripPrefix=1
```

即前端经网关 `http://<gateway>/flow/**` 转发到本服务，`StripPrefix=1` 去掉 `/flow` 前缀。
非 local 环境（走 Nacos / 配置中心）需在网关对应配置中补充同样的路由。

## 流程定义发布

模板的设计产物保存在 `flow_template.bpmn_xml`，发布时部署到 Flowable 并回写 `flowable_def_id` / `version`：

| 触发方式 | 说明 |
|---|---|
| `POST /template/upsert` 带 `bpmnXml` | 仅保存设计（落库 + 悬空引用清洗），**不会部署** |
| `POST /template/deploy` `{ "id": 模板ID }` | 手动发布：部署当前 bpmnXml 到 Flowable，回写 flowableDefId / version |

部署约定（`io.zz.flow.template.deploy.TemplateProcessDeployer`）：

- 资源名固定为 `{code}.bpmn20.xml`（Flowable 仅识别 `.bpmn20.xml` / `.bpmn` 后缀）；
- 同一流程编码重复发布会由 Flowable 递增流程定义版本，模板 `version` 同步为该版本号；
- 部署后若 XML 中找不到可用的 `process`，自动删除该次部署，避免 `ACT_RE_*` 残留无效版本；
- 有租户上下文时按租户部署，防止不同租户同编码流程被当成同一流程的版本；
- 部署与业务写操作在同一事务内，任一步失败整体回滚；
- 入库/部署前自动清洗悬空引用（`BpmnXmlSanitizer`）：设计器删除节点后残留的
  `sequenceFlow`（sourceRef/targetRef 指向已删除元素、且没有 DI）会导致引擎校验报
  `IDREF 'xxx' 没有 ID/IDREF 绑定`，清洗会移除这类连线及其 `incoming`/`outgoing`、
  `BPMNEdge` 引用，并把清洗后的 XML 回写库中，保证设计器下次加载内容合法。

## 流程实例与审批（简易流程）

发起（填写表单 → 提交 Flowable）、我的申请、待办/已办审批、撤销。相关表：

| 表 | 说明 |
|---|---|
| `flow_instance` | 流程实例（申请单）：标题、表单数据快照、发起人、状态（RUNNING/APPROVED/REJECTED/CANCELLED）、引擎流程实例ID |
| `flow_instance_task` | 审批任务（办理记录）：与 Flowable 任务一一对应，驱动待办/已办列表；办理只更新状态留痕，不删除。委托记 `owner_person_id`（委托人）+ `assignee_person_id`（代办人），加签记录以 `sign_type` 标识 |
| `flow_instance_cc` | 抄送记录（「抄送我的」）：流程流经抄送节点后按该节点配置的抄送人生成，按 `(instance_id, node_id, cc_user_id)` 幂等 |
| Flowable `ACT_*` | 引擎侧流程状态权威（运行实例 / 任务 / 历史），业务表通过 `flowable_process_instance_id` 关联 |

> Flowable 自带的 `ACT_*` 表是引擎内部结构，不带业务上下文（标题、表单快照、发起人、租户语义），
> 且无法按项目分页/DTO 规范查询，因此「我的申请 / 待办审批」由上述两张业务表承载，
> 流程状态（推进 / 终止）仍以引擎为准，业务表 status 由服务端同步维护。

### 接口

| 接口 | 说明 |
|---|---|
| `POST /instance/startable` | 可发起的流程（已启用 + 已发布 + 非只能系统发起） |
| `POST /instance/start` | 发起：`{templateId, title, formData}`，formData 同步作为流程变量 |
| `POST /instance/page` / `list` / `detail` / `stat` | 我的申请查询（`applicantPersonId` 传当前用户；detail 带 `needTasks=true` 返回审批流水） |
| `POST /instance/cancel` | 撤销（仅发起人本人、审批中） |
| `POST /instance-task/page` / `list` / `detail` / `stat` | 待办/已办查询（`mine=true` + `assigneeId` 表示"我的"：指定给我 + 公共待办）；`ownerId` 查「我委托出去的」代办中待办 |
| `POST /instance-task/approve` | 审批：`{id, action: APPROVED/REJECTED, comment}` |
| `POST /instance-task/transfer` | 转交：`{id, targetPersonId, comment}`，待办改归目标人（原地改派） |
| `POST /instance-task/delegate` | 委托（代办）：`{id, targetPersonId, comment}`，代办人办完即可，委托人仍可追溯 |
| `POST /instance-task/undelegate` | 解除委托：`{id, comment}`，代办人退回 / 委托人收回 |
| `POST /instance-task/add-sign` | 加签：`{id, personIds: [], type: BEFORE/AFTER/PARALLEL, comment}`，追加必审人 |
| `POST /instance-task/cancel-sign` | 撤回加签：`{id, personIds?: [], comment}`，只撤未办理的加签待办 |
| `POST /instance-cc/page` / `list` / `detail` / `stat` | 抄送我的查询：`ccPersonId` 传当前用户，`needInstance=true` 返回申请单摘要，可按申请标题 / 状态过滤 |

### 动作层（processor）

动作不再堆在 `InstanceServiceImpl` / `InstanceTaskServiceImpl`，与 `io.zz.ecs.order.processor` 同构：

`Action 枚举（持有处理器 Class）` → `Service#process(ProcessReq)`（统一入口、`@Transactional`）→
`ApplicationContext.getBean(action.getProcessor())` → `XxxProcessor#process(ProcessContext)` → `ProcessResult`。

| 契约 | Action | 处理器包 |
|---|---|---|
| `InstanceProcessor` | `START` / `CANCEL` | `processor/instance/impl` |
| `InstanceTaskProcessor` | `APPROVE` / `TRANSFER` / `DELEGATE` / `UNDELEGATE` / `ADD_SIGN` / `CANCEL_SIGN` / `TIMEOUT` | `processor/task/impl` |

- 入口按 `Action.loadInstance` / `loadTask` 预加载单据，动作业务参数放 `ProcessReq.params`，由处理器私有
  `Param` 用 `ProcessContext#params(Class)` 解析，新增参数不改公共请求模型；返回模型统一放 `ProcessResult.data`。
- `AbstractInstanceTaskProcessor` 是任务表统一写入口，并集中维护会签阈值、加签顺序、字段权限与办理留痕；
  processor 与 `InstanceTaskSynchronizer` 的所有任务写操作都收敛到 `InstanceTaskService#upsert`（新增 /
  局部更新 / 带 CAS 的显式置空），由服务统一补操作人、回查快照并在事务提交后发变更事件；Mapper 只用于查询。
  需要 CAS 条件或把字段置回 null 时传 `UpsertReq.patch`，其余局部更新直接传 `id + 非 null 字段`。
  实例侧写入走 `InstanceService` 的内部编排方法（`finish` / `upsert` / `syncTasks` / `syncCcs`）；
  表单回写用 `upsert` 做局部更新，只传 `id + formData`（合并后的完整快照），流程变量只写本次变更字段。
  `START` 先启动引擎再经 `upsert` 一次性落库（创建事件含完整引擎实例ID），`finish` 终态回填同样发变更事件。
- 抄送写入收敛到 `InstanceCcService#upsert`（按 `(instanceId, nodeId, ccPersonId)` 幂等、统一补操作人、写库后发事件），
  `InstanceCcSynchronizer` 与 Mapper 只做查询；并行插入的唯一键竞态由服务层吞掉且不发重复事件。
- 既有 HTTP 端点与请求/返回结构不变，Controller 只做 `toProcessReq()` 适配；新增动作 = 加一个 `@Component`
  处理器 + 一个 Action 枚举项 + 一个端点。
- `TIMEOUT` 是内部动作，由 `InstanceTimeoutJob` / 全量兜底走 `process` 分发，与人工办理共用审批口径；
  事件链路不再每轮扫超时。

### 运行约定（`io.zz.flow.instance`）

- **发起**：按模板当前 `flowableDefId`（指定版本）启动，申请单号作 businessKey；表单数据既落库快照、
  又原样作为流程变量（条件分支表达式依赖）；启动后按引擎活跃任务生成待办记录（按 `flowableTaskId` 幂等）。
- **审批人解析**：指定成员（assignee）→ 候选人员（每人一条，任一人办结后其余取消）→
  候选组 / 未指定（公共待办，`assignee` 为空，任一登录人员可签收办理）。
  解析为空的待办再按节点 `noUserHandler` 策略处理（见下节「节点审批策略」）。
- **工作组（人员组）**：设计器「审批人规则 = 工作组」编译为
  `${wflowAssignee.usersOfGroups(execution, 'groupIds')}`，由本服务按 `flow_work_group` /
  `flow_work_group_member`（只取 `ENABLE` 组）解析成员并展开为 candidateUsers；
  组维护走 `/work-group/{web-options,page,list,detail,upsert,stat}`（成员全量覆盖）。
  组与 iam 角色 / MDM 组织解耦：改组不影响已发布定义，也不产生 Flowable 组身份（不使用 `candidateGroups`）。
  同一份工作组也供 ticket-server 派单/认领使用：对外契约 `WorkGroupApi#memberPersonIds` →
  `POST /work-group/member-person-ids`，复用 `WorkGroupService.memberPersonIds`，只取 ENABLE 组。
- **同意**：未签收任务先签收给办理人再办结，推进流程；会签节点按审批策略累计通过人数，
  未达阈值只记办理记录、不推进；走完所有节点后实例置为 `APPROVED`。
- **驳回**：终止引擎流程实例（历史保留），实例置为 `REJECTED`，其余待办取消。会签下同样适用（一票否决）。
- **转交**：本人未办理的待办可转给指定人员（`POST /instance-task/transfer`）：引擎侧改受理人
  （指定人任务改签收人，候选任务替换候选人身份链接），待办记录**原地改派**给目标人，转出人随之查不到该待办。
  不新增记录，所以顺序会签的轮次与会签通过阈值都不受影响；转交原因写入审批意见、修改人记录转出人，便于追溯。
- **委托（代办）**：本人未办理的待办可委托给指定人员代办（`POST /instance-task/delegate`）：引擎侧走
  `delegateTask`（`owner`=委托人、`assignee`=代办人、`delegationState=PENDING`），本表原地改派受理人并把委托人记入
  `owner_person_id`/`owner_name`，代办人办结时先 `resolveTask` 再办结，引擎历史仍能追溯到委托人。
  与转交的差别是「代办」而非「易主」：委托人可用 `ownerId` 查出「我委托出去的」待办，也可随时收回
  （`POST /instance-task/undelegate`，代办人同样可退回）。链式委托保留最初的委托人。
- **加签**：当前办理人可给本节点追加必审人（`POST /instance-task/add-sign`，支持多人）：不新增引擎任务，
  只在同一 `flowableTaskId` 下追加 `PENDING` 记录，记录上以 `sign_type` 标识加签类型。加签后该节点按
  **全员同意**统计（或签节点一旦加签也不再「一人办结」），顺序为：`BEFORE` 前加签人 → 本人 → `AFTER` 后加签人，
  `PARALLEL` 并行加签与本人同时审批，无先后限制。加签人不是引擎候选人，`InstanceRuntimeSyncJob` 的
  「按候选人重新对齐待办」会跳过加签记录，不会误取消。
- **撤回加签**：加签发起人或加签人本人可撤回本节点**尚未办理**的加签待办
  （`POST /instance-task/cancel-sign`，可只撤指定加签人）：只把业务记录置为「已取消」，不动引擎任务；
  加签人已同意的记录不可撤回。撤回后节点通过口径自动回退——没有加签人时恢复按节点策略统计
  （或签一人办结即可），仍有加签人时继续全员同意。
- **我委托的**：委托出去的待办按 `ownerId` 查询（受理人已改为代办人），前端「待办审批」页签旁有
  「我委托的」入口，可在详情里解除委托（收回）；代办人办结后该待办不再出现在委托人的列表中。
- **并发**：办理前校验引擎任务是否仍存活，若已被其他审批人办结则提示「请刷新后查看最新进度」，
  避免会签最后几人同时提交时抛出引擎异常。
- **撤销**：发起人终止引擎实例并取消全部待办，实例置为 `CANCELLED`。
- **待办对齐**：`InstanceRuntimeSyncJob`（低频全量兜底）与 iam 组织变更事件（按租户定点）按引擎当前候选人重算会签待办
  （补建新增候选人、取消已移出候选人的未办理待办，已办结记录不变），用于组织调整后的补偿；
  引擎事件链路不做这一步。
- **运行时补偿（延迟器 / 异步节点）**：延迟器编译为 BPMN 定时器中间捕获事件，到点由 Flowable 异步执行器推进流程；
  该推进不经过业务接口，因此不会触发待办/抄送同步，流程走完也不会回填实例终态。补偿链路：
  1. **登记**：`FlowableInstanceEventListener` 监听 `TASK_CREATED`/`TASK_COMPLETED`/`ACTIVITY_COMPLETED`/`PROCESS_COMPLETED`/
     `PROCESS_CANCELLED`/`TIMER_FIRED`，按 `processInstanceId` 合并登记「事件类型 + 线程可见的租户」
     （引擎构建期注册、零业务依赖；事务未提交，不发消息）；待发布集合有 1 万条上限；
  2. **发布 / 消费**：`FlowableInstanceEventListener` 每 1s（独立 `flowRuntimeScheduler`）把登记的待发布信号
     合并发布成 `FlowEventCode.FLOW_INSTANCE_CHANGED` 事件；事件体带 `processInstanceId / tenantId / eventTypes / occurredAt`。
     `FlowableInstanceEventConsumer` 有租户提示时直接切上下文，没有才跨租户反查；按 `eventTypes` 生成
     `RuntimeSyncExecutor.SyncHint`，只跑相关分支（`TASK_CREATED` 只生成待办、`PROCESS_*` 只补抄送 + 回填终态），
     提示缺失或未知类型退化为全量。具体变更仍按引擎权威状态重放，重复投递 / 乱序幂等。
     发布失败按指数退避回灌（最多 8 次，超限丢弃由兜底覆盖）；
  3. **定点超时**：超时是时间驱动、引擎不会在到点发事件，由 `InstanceTimeoutJob` 每 30s 查「超过最小限时窗口的
     PENDING 待办」，按实例去重后走 `TIMEOUT` 动作；事件链路不再每轮扫超时；
  4. **兜底**：`InstanceRuntimeSyncJob` 每 5 分钟全量轮转扫描（分布式锁保证单节点执行），覆盖事件丢失、
     服务重启、跨天的长延迟。事件链路承担实时性后不再需要 30s 全量扫。
  三条链路都复用 `RuntimeSyncExecutor`（幂等）：它按 `processInstanceId` 取分布式锁串行化，并把整轮同步放进
  一个事务，抢不到锁直接跳过（由下一轮覆盖）。`flow_instance_task` 没有能兼容「撤回加签后再次加签」的唯一键
  （同一引擎任务 + 同一人会合法出现多条），因此用锁 + `(flowableTaskId, assigneePersonId)` 精确幂等键防并发重复插入，
  而不是加数据库唯一键；待办同步也只回查本轮活跃任务涉及的记录，不再全量拉回 JVM。
- **组织 / 人员变更事件**：`event/outer/IamEventCode` 订阅 iam-server 的 `role-upserted` / `account-upserted`；
  `event/outer/MdmEventCode` 订阅 mdm-server 的 `mdm-org-upserted` / `mdm-person-upserted`
  （跨服务订阅必须显式覆写 `getServerName()`，否则会注册成 flow-server 自己的事件码）。
  `IamOrgChangedHandler` 按事件头里的租户切上下文，定点重对齐该租户审批中实例的待办（单租户单次上限 1000 条）。
  注意：BPMN 审批人表达式在任务创建时求值并固化在引擎身份链接里，本链路只保证业务表与引擎当前身份链接对齐，
  **不会重新求值 MDM 人员 / 组织数据**；跨服务投递依赖 MQ 消费入口（见下节）就绪后才真正生效。
- **可观测性**：`FlowRuntimeMetrics` 累计登记 / 发布 / 消费耗时与失败 / 全量兜底命中 / 锁竞争跳过 / 超时与组织对齐次数，
  每 60s 打一条汇总日志，工程未引入 Micrometer。可用 `published : consumed : jobFinished` 判断事件链路是否
  真正接管实时同步，再决定是否继续下调兜底频率。
  **多租户**：定时任务没有登录上下文，直接查询会被租户隔离过滤成
  `tenant_id = -1`，因此先跨租户取出「存在审批中实例」的租户，再逐个租户切换上下文（`DataIsolationContext.init`）扫描。
- **事件模式**：`io.zz.support.event.event-supplier=ROCKETMQ`（`application.yml` 全局；本地排障可在
  `application-local.yaml` 临时改回 `LOCAL`）。`server/pom.xml` 显式引入 `rocketmq-spring-boot-starter`
  （`event-support-lib` 里它是 `provided`），`rocketmq.name-server` / `producer.group` 由环境变量或配置中心覆盖。
  默认 topic 为框架 `EVENT_TOPIC`、tag 为事件码，消费端需有
  `@RocketMQMessageListener(consumerGroup=..., topic=EVENT_TOPIC)` 入口；建议以 `processInstanceId` 作
  shardingKey 保证同实例有序。消息由 broker 持久化，但 `RocketMQEventProducer` 默认异步发送，失败只走
  `SendCallback.onException` 日志，publisher 的 catch 捕获不到，因此全量补偿不能去掉。
  切回 `LOCAL` 只需改 `event-supplier`，事件码 / 事件体 / handler 链路不用改。
- **数据变更事件**（与上面的「引擎推进信号」分开）：服务内事件码统一收敛在 `event/inner/FlowEventCode`，
  `InstanceService#upsert` / `InstanceTaskService#upsert` / `InstanceCcService#upsert` 分别发
  `INSTANCE_UPSERTED` / `INSTANCE_TASK_UPSERTED` / `INSTANCE_CC_UPSERTED`；事件体带 `newValue / oldValue`
  （新增时 oldValue 为 null），只有真的写库才发、且默认走 `TransactionUtils.afterCommit`（事务回滚不误发）。
  事件体 / 日志 handler 分别在 `event/inner/` 下的 `payload/` 与 `handler/`；批量取消待办会先查出记录再逐条
  upsert，因此每条记录各发一条事件。`START` 创建与 `finish` 终态回填也已纳入 `INSTANCE_UPSERTED`，
  订阅方能拿到完整状态流（抄送记录只新增不修改，`oldValue` 恒为 null）。
- **抄送**：设计器把抄送人写入抄送节点（serviceTask）的 `flowable:field name="ccUsers"`；发起与每次审批后，
  按引擎历史中**已执行完成**的抄送节点生成 `flow_instance_cc` 记录（未到达的分支不抄送），
  `dedupe` 键为 `(instance_id, node_id, cc_user_id)`，抄送不产生待办、不影响流程推进。
  抄送节点解析按流程定义ID缓存，历史查询只取已完成活动（`finished()`），避免每轮把整条历史拉回 JVM。
  抄送人当前只支持「指定人员」（设计态确定）；部门主管 / 系统角色等运行期解析规则暂未开放。
- **事务**：引擎操作与业务表写入同在 Spring 事务内（共享数据源），任一步失败整体回滚。

### 节点审批策略（`approvalPolicy`）

设计器把审批节点的策略（会签方式 / 签字 / 审批人为空 / 同人处理 / 限时）编译为 userTask 上的
`flowable:field name="approvalPolicy"`，值为 JSON，**随 bpmnXml 落库**，不额外建表。查询入口为
`ProcessRuntimeGateway.taskPolicy(processDefinitionId, activityId)`（带进程内缓存，部署产物不可变，无需失效）。

- **只写非默认项**：与默认值相同的配置不落库，缺省即当前语义（或签 / 无需签字 / 自动通过 / 本人审批 / 不限时）。
- **修改前端编译器（`simple/compiler.ts` 的 `approvalPolicyOf`）时必须同步 `ProcessRuntimeGateway.TaskPolicy` 字段**，
  解析失败会降级为默认策略，不会阻断流程。

| 字段 | 取值 | 缺省 | 运行时行为 |
|---|---|---|---|
| `taskMode` | `{type: OR/NEXT/AND}` | `OR` | `AND/NEXT` 为会签（需全部同意）：按同一 `flowableTaskId` 的审批记录累计通过人数，全部同意才办结引擎任务；`NEXT` 额外要求前序审批人先办。驳回不分会签与或签，任一审批人驳回即终止流程（一票否决） |
| `needSign` | `true` | `false` | 仅落库，尚未强制校验签字 |
| `noUserHandler` | `{type: TO_NEXT/TO_REFUSE/TO_ADMIN/TO_USER, assigned}` | `TO_NEXT` | 审批人解析为空时：自动通过 / 自动驳回 / 保留公共待办 / 转交 `assigned` |
| `sameRoot` | `{type: TO_SELF/TO_LEADER/TO_SKIP}` | `TO_SELF` | 尚未接入，非默认值在设计器侧会被拦截保存 |
| `timeout` | `{enable, time, timeUnit: M/H/D, type: TO_PASS/TO_REFUSE/NOTIFY}` | 关闭 | `TimeoutTaskProcessor`（`InstanceTaskProcessor.Action.TIMEOUT`）超时自动通过 / 驳回；由 `InstanceTimeoutJob`（30s 定点扫到期待办）与 `InstanceRuntimeSyncJob`（5min 全量兜底）驱动；`NOTIFY` 无消息通道，暂不处理 |

消费方：`ApproveTaskProcessor`（会签阈值）、`TimeoutTaskProcessor`（限时）、
`InstanceTaskSynchronizer.applyNoUserPolicy`（无人处理）、`InstanceTimeoutJob`（30s 定点）、
`InstanceRuntimeSyncJob`（5min 兜底）。

> 会签统计口径为「同一 `flowableTaskId` 且非 `CANCELLED` 的审批记录」，因此只有候选人员（多审批人）节点才会生效；
> 指定单人的节点只有一条记录，阈值恒为 1，等价或签（设计器已把单人节点归一化为或签）。
> 会签不提供「自定义通过比例」，存量 `CUSTOM` 配置会在设计器侧提示改选并拦截保存。

### 已知限制（后续可扩展）

- 「自动通过」编译为 `flowable:expression="${execution}"` 的空服务任务，「自动驳回」编译为
  写入 `wflowAutoResult=REFUSE` 的终止结束事件，两者都不依赖后端 Bean；发起后若引擎实例已结束，
  由 `ProcessRuntimeGateway.isAutoRefused` 区分「自动驳回（REJECTED）」与「正常走完（APPROVED）」。
  旧版本编译器产出的 `${wflowAutoApprove}` / `${wflowAutoRefuse}` 定义残留在库里，必须先在设计器
  重新保存并发布，否则发起时报 `Cannot resolve identifier 'wflowAutoApprove'`。
- 系统角色来自 iam 账号域、部门主管来自 MDM 组织域，二者统一经 `PersonResolver` 映射为 MDM 人员ID；
  解析为空时按节点 `noUserHandler` 处理（缺省自动通过），需要「必须有人审批」的场景应显式配置为 `TO_REFUSE` 或 `TO_ADMIN`。
- 审批签字（`needSign`）与同人处理（`sameRoot`）尚未接入运行时，设计器侧禁止配置为非默认值。
- `startScope`（可发起数据范围）暂未做发起权限校验。
- 加签只能撤回「尚未办理」的记录（`/instance-task/cancel-sign`）：加签人已同意的属于既成事实，
  需要撤销只能终止实例；委托可随时由委托人或代办人解除（`/instance-task/undelegate`）。
- 委托是「单次委托」（针对某条待办），长期委托（某人的待办自动转给代办人）尚未实现。
- 审批人姓名落在 `assignee_person_name`，生成待办时由 MDM 人员主数据批量回写，前端不再按账号ID反查姓名。
- 组织 / 人员变更事件只做「业务待办表 ↔ 引擎当前身份链接」对齐；BPMN 审批人表达式在任务创建时求值后固化，
  已生成任务不会因 MDM 组织 / 人员调整自动换人，需在引擎侧重建身份链接（尚未实现）。
- MQ 发送 / 消费链路尚未补齐（同步发送 Context、shardingKey、`@RocketMQMessageListener` 入口、消费失败重试）；
  在此之前 `ROCKETMQ` 模式下跨服务订阅（iam / mdm 变更）与实时事件链路不真正生效，一致性由本地链路 +
  5min 全量兜底承担。相关优化待后续补。

## 后续可扩展方向

- 历史流程 / 任务查询（基于 Flowable HistoryService 的已终结实例归档）
- 人员 / 组织主数据变更时支持审批人重新求值（当前只做身份链接对齐）
- 抄送（cc 节点）对接通知服务；委托 / 加签的通知提醒（转交、委托、加签已支持）
- 委托规则化：按「长期委托」（某人的待办自动转给代办人）代替当前的单次委托
