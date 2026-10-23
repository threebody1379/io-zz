# 流程引擎服务（flow）

基于 [Flowable 8.0.0](https://www.flowable.com/open-source) 的流程引擎模块，提供流程定义、流程实例、任务、历史等 BPM 能力。
模块结构参考 `zz-server-uc`，划分为 `api`（对外 API 约定）与 `server`（Spring Boot 启动入口 + 业务实现）。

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
| `flow_instance_task` | 审批任务（办理记录）：与 Flowable 任务一一对应，驱动待办/已办列表；办理只更新状态留痕，不删除 |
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
| `POST /instance/page` / `list` / `detail` / `stat` | 我的申请查询（`applicantId` 传当前用户；detail 带 `needTasks=true` 返回审批流水） |
| `POST /instance/cancel` | 撤销（仅发起人本人、审批中） |
| `POST /instance-task/page` / `list` / `detail` / `stat` | 待办/已办查询（`mine=true` + `assigneeId` 表示"我的"：指定给我 + 公共待办） |
| `POST /instance-task/approve` | 审批：`{id, action: APPROVED/REJECTED, comment}` |
| `POST /instance-cc/page` / `list` / `detail` / `stat` | 抄送我的查询：`ccUserId` 传当前用户，`needInstance=true` 返回申请单摘要，可按申请标题 / 状态过滤 |

### 运行约定（`io.zz.flow.instance`）

- **发起**：按模板当前 `flowableDefId`（指定版本）启动，申请单号作 businessKey；表单数据既落库快照、
  又原样作为流程变量（条件分支表达式依赖）；启动后按引擎活跃任务生成待办记录（按 `flowableTaskId` 幂等）。
- **审批人解析**：指定成员（assignee）→ 候选用户（每人一条，任一人办结后其余取消）→
  候选组 / 未指定（公共待办，`assignee` 为空，任一登录用户可签收办理）。
- **同意**：未签收任务先签收给办理人再办结，推进流程；走完所有节点后实例置为 `APPROVED`。
- **驳回**：终止引擎流程实例（历史保留），实例置为 `REJECTED`，其余待办取消。
- **撤销**：发起人终止引擎实例并取消全部待办，实例置为 `CANCELLED`。
- **抄送**：设计器把抄送人写入抄送节点（serviceTask）的 `flowable:field name="ccUsers"`；发起与每次审批后，
  按引擎历史中**已执行完成**的抄送节点生成 `flow_instance_cc` 记录（未到达的分支不抄送），
  `dedupe` 键为 `(instance_id, node_id, cc_user_id)`，抄送不产生待办、不影响流程推进。
- **事务**：引擎操作与业务表写入同在 Spring 事务内（共享数据源），任一步失败整体回滚。

### 已知限制（后续可扩展）

- 「自动通过」编译为 `flowable:expression="${execution}"` 的空服务任务，「自动驳回」编译为
  写入 `wflowAutoResult=REFUSE` 的终止结束事件，两者都不依赖后端 Bean；发起后若引擎实例已结束，
  由 `ProcessRuntimeGateway.isAutoRefused` 区分「自动驳回（REJECTED）」与「正常走完（APPROVED）」。
  旧版本编译器产出的 `${wflowAutoApprove}` / `${wflowAutoRefuse}` 定义残留在库里，必须先在设计器
  重新保存并发布，否则发起时报 `Cannot resolve identifier 'wflowAutoApprove'`。
- 候选组（按系统角色审批）的成员解析依赖 uc 组织数据，当前按公共待办处理。
- `startScope`（可发起数据范围）暂未做发起权限校验。
- 本模块尚未接入事件（RocketMQ）与 uc 用户信息查询，审批人姓名由前端按 ID 反查展示。

## 后续可扩展方向

- 历史流程 / 任务查询（基于 Flowable HistoryService 的已终结实例归档）
- 与 uc 的用户 / 组织（候选人、审批人姓名回查）打通，替换前端反查
- 抄送（cc 节点）对接通知服务；任务转办 / 委托 / 加签
