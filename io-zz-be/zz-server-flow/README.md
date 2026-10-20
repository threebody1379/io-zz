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

## 后续可扩展方向

- 流程实例启动、任务签收 / 办结、候选人与候选组
- 历史流程 / 任务查询
- 与 uc 的用户 / 组织（候选人）打通
