# io-zz-be 后端开发规范（AI 必读）

本文件是仓库的**唯一入口规范**，CodeBuddy / Cursor / Claude Code / GitHub Copilot 等 AI 编程工具都会在会话开始时加载它。
详细规则按主题拆分存放，按需阅读即可，**不要凭猜测写代码**。

## 0. AI 上下文资产（docs/vibe）

本仓库前后端的 AI 上下文资产（规则 / 技能 / 关联关系）统一维护在 `docs/vibe/`，后端部分已迁入并删除原 `io-zz-be/.vibe/`：

- 后端详细规则（主题化 `*.mdc`）：`docs/vibe/rules/be/`
- 后端代码模板（脚手架 `*.tpl`）：`docs/vibe/skills/be/`
- 后端规则清单、加载关系与已知漂移：`docs/vibe/rules/be/README.md`
- 后端模板 ↔ 规则 ↔ 验收项映射：`docs/vibe/skills/be/README.md`

本文下方的「详细规范索引（§3）」仅做入口指针，规则正文以 `docs/vibe/rules/be/*.mdc` 为准；模板以 `docs/vibe/skills/be/*.tpl` 为准。

## 1. 项目是什么

多模块 Maven 后端工程 `io.zz`，Java 25 + Spring Boot 4.1 + MyBatis-Plus 3.5.17 + MapStruct 1.6.3 + RocketMQ + Nacos + MySQL。
统一版本 `${revision}`（当前 `2026.08-SNAPSHOT`），BOM 在 `zz-dependencies`。

模块地图：

| 模块 | artifactId | 职责 |
| --- | --- | --- |
| `zz-dependencies` | - | 依赖 BOM，版本集中管理 |
| `zz-gateway` | - | 网关 |
| `zz-support-libs/common-support-lib` | `common-support-lib` | `Zssert`、`ResultCode`、`WebOperator`、JSON/工具类 |
| `zz-support-libs/dao-support-lib` | `dao-support-lib` | `UpsertEntity`、QueryWrapper 工具、`BitMask`、分页转换 |
| `zz-support-libs/event-support-lib` | `event-support-lib` | 事件生产/消费（RocketMQ） |
| `zz-support-libs/web-support-lib` | `web-support-lib` | Web 层通用配置、返回值、异常处理、trace |
| `zz-server-infra/api` | `zz-infra-api` | **对外契约**：`@HttpExchange` 声明式 HTTP 接口，供其它服务引用 |
| `zz-server-infra/server` | `zz-infra-server` | **业务实现**：controller / service / entity / dao / event |
| `zz-server-agent` | - | **智能体（Agent）**：形态编排（ReAct/Flow/Sequential/Parallel/LlmRouting/Supervisor/Loop/A2A）、技能/工具关联、模型配置；模型字段按 type 存于 `agent.config` JSON |
| `zz-server-report/server` | `zz-report-server` | **报表（Report）**：报表数据集（DSL→SPL，润乾 esproc JDBC 驱动）、报表定义（列表/大屏展示配置，引用数据集），端口 8096，业务根包 `io.zz.report` |
| `zz-server-member/server` | `zz-member-server` | **会员中心（Member）**：会员主档、积分/余额账户与流水、权益规则与发放，端口 8100、库 `zz_member`，业务根包 `io.zz.member`；由 `ecs/member` 移植，表与接口沿用 `member_*` 命名 |
| `zz-server-sns/server` | `zz-sns-server` | **社交（SNS）**：小程序 / 小红书粉丝与消息，端口 8101、库 `zz_sns`、应用码 `010`，业务根包 `io.zz.sns`；已有账号主档 CRUD（`/account/**`） |

业务代码根包：`io.zz.infra.<模块名>`。新增业务模块一律照抄 `docs/vibe/skills/be/` 下的代码模板（`Entity/Service/ServiceImpl/Controller/Mapper/BeanConverter/Event*` 等），并遵循 `docs/vibe/rules/be/*.mdc` 规则。

## 2. 不可违反的铁律

1. **`docs/vibe/skills/be` 是唯一范式**：新增模块前先读 `docs/vibe/skills/be/*.tpl` 全部模板与 `docs/vibe/rules/be/*.mdc` 对应主题规则，再动手（规范正文已沉淀在模板与规则中，不依赖任何示例包）。
2. **分层不可越级**：`controller → service(接口+impl) → mapper → entity`。Controller 不注入 Mapper、不写 SQL；Service 不出现 `HttpServletRequest`/`@RequestParam`。
3. **构造器注入**：一律 `@RequiredArgsConstructor` + `private final`，禁止字段 `@Autowired`。
4. **全部接口用 POST + `@RequestBody`**：路径 `@RequestMapping("/xxx")`，方法 `@PostMapping("/page|list|detail|upsert|web-options")`；`detail` 复用 `ListReq`（id 必填）按 id 查单条，查不到抛 `ResultCode.ENTITY_NOT_FOUND`。统计接口 `stat` **默认不生成**，仅模块明确需要聚合统计时按需添加。
5. **请求/返回模型定义在 Service 接口内**：`ListReq` / `PageReq` / `UpsertReq` / `UpsertDTO` / `XxxDTO` 都是 `XxxService` 的静态内部类；Controller 只定义自己的 `XxxReq` 并 `toReq()` 转换。
6. **写操作必须带操作人**：Controller 写接口方法入参声明 `WebOperator operator`，由 `WebOperatorResolver` 从登录上下文自动注入（未登录为 `WebOperator.EMPTY`），**不放进 HTTP 请求体**；落库时填 `creator/creatorId/modifier/modifierId`。
7. **查询必须防全表扫描**：`list` 一律带 `limit`（默认 200），关联数据 `limit 10000`。
8. **更新前判空**：`updateById` 前用 `MybatisPlusHelper.nonNullContent(entity, "id")`，避免除 id 外全 null 导致 SQL 异常。
9. **变更必须发事件**：数据发生实际变化时发 `XxxUpserted` 事件，payload 带 `newValue` / `oldValue`。
10. **校验用 `Zssert`**：不用 `assert`、不手写 `throw new RuntimeException`、不返回错误码。
11. **统计接口按需生成，默认不加；需要时统一走 `SimpleStatHelper`**：新模块脚手架默认不含 `stat`；确需聚合统计时才添加 `POST /xxx/stat`，Service 定义 `StatReq extends ListReq`（只多一个 `@CriteriaField(ignore = true) SimpleStatHelper.StatReq stat`），ServiceImpl 一行 `SimpleStatHelper.stat(Xxx.class, baseMapper, req.toQueryWrapper(), req.getStat())`，返回 `List<Map<String, Object>>`；**不手写聚合 SQL、不发事件、不带操作人**。
12. **SQL 变更必须打印 `ALTER TABLE` 迁移 DDL**：任何涉及表结构的变更（增删列 / 索引 / 约束 / 改类型等），改完建表脚本（`*.sql`）后，**必须同时把对应的 `ALTER TABLE` 迁移语句打印出来**，供存量库升级使用；不能只改建表脚本就完事。建表脚本仅用于全新环境初始化，存量环境靠 `ALTER` 迁移。若涉及存量数据搬运（如字段从主表挪到 JSON），迁移前先 `UPDATE` 回填再 `ALTER` 删列。
13. **业务异常尽量用 `BusinessException` + `ResultCode.toException`**：尽量不直接 `new RuntimeException` / `new IllegalStateException` / `new IllegalArgumentException` 等原生异常向外抛，优先用 `ResultCode.X.toException("自定义消息"[, Throwable])` 抛出，让异常码与全局异常处理、前端提示对齐。`ResultCode` 语义不够时优先复用相近已有码（外部调用失败用 `NETWORK_FAILURE`、实体缺失用 `ENTITY_NOT_FOUND`、参数错误用 `INVALID_PARAMS`），尽量不要为图省事 new 字符串异常或套壳原生异常。
14. **一个 service 包只保留一个 `BeanConverter`**：同一 service 包（如 `io.zz.ticket.ticket.service`）下所有 Entity → DTO 映射都写进唯一的 `BeanConverter`，不要按实体拆成多个 `XxxBeanConverter`；新增子域时直接往该文件加方法（每个方法带 `@BeanMapping(builder = @Builder(disableBuilder = true))`），ServiceImpl 统一注入 `BeanConverter`。

## 3. 详细规范索引

| 主题 | 文件 | 什么时候读 |
| --- | --- | --- |
| 分层与包结构 | `docs/vibe/rules/be/zz-architecture.mdc` | 新增模块、调整目录 |
| 持久层（Entity/Mapper/查询/分页/统计/特性位） | `docs/vibe/rules/be/zz-persistence.mdc` | 建表、写查询、写分页、写统计 |
| Service 与事件 | `docs/vibe/rules/be/zz-service-event.mdc` | 写 upsert/stat、发事件、写消费者 |
| Controller 与对外 API | `docs/vibe/rules/be/zz-web-api.mdc` | 写接口、DTO、Feign |
| 新增模块脚手架 | `docs/vibe/rules/be/zz-new-module.mdc` | **一次性生成整个模块时必读** |
| 已知坑位 | `docs/vibe/rules/be/zz-pitfalls.mdc` | 任何时候（已 always 加载） |

代码模板（可直接复制后替换 `Xxx`/`xxx`）：`docs/vibe/skills/be/`

```
Entity.java.tpl  Mapper.java.tpl  Service.java.tpl  ServiceImpl.java.tpl  Controller.java.tpl
BeanConverter.java.tpl  EventCode.java.tpl  EventHandler.java.tpl  EventPayload.java.tpl  api.http.tpl
```

## 4. 敏感字段加密（@EncryptField）

实体 String 字段只标注 `@EncryptField` 即自动加解密，实现见
`zz-support-libs/dao-support-lib/.../mybatisplus/plugins/encrypt/`（`EncryptInterceptor` 统一处理 + `AESEncryptor`）。

1. **禁止再配 `@TableField(typeHandler = ...)`**：加密由拦截器统一处理，重复挂载会二次加密。
2. 加密是**确定性**的（相同明文 → 相同密文），因此 `=` / `!=` / `IN` 可正常检索；`LIKE` 等模糊匹配不支持（密文无法模糊匹配），`wrapper.setSql("col = 'x'")` 这类硬拼 SQL 也不会被加密。
3. 建表要给密文预留长度，约为 `(明文字节数 + 16) / 3 * 4`，如明文 64 字符建议 `varchar(128)`。
4. 服务必须配置 `io.zz.support.dao.encrypt.key`（Base64 的 16/24/32 字节 AES 密钥），缺省开启加密时没有密钥会启动失败；本地调试密钥统一写在后端根目录 `application-local.yml`（由各服务 `application-local.yaml` 通过 `spring.config.import` 引入），其它环境由配置中心/环境变量覆盖。
5. 历史明文数据解密失败时保留原值并打 warn 日志，便于灰度迁移。

## 5. 本地环境与验证

- 依赖环境（MySQL / Redis / Nacos / RocketMQ）的 podman 启动命令见 `ENV.md`。
- 改完代码必须能编译：`mvn -o -q -pl zz-server-infra/server -am compile`。
- 接口自测脚本放 `zz-server-infra/server/src/test/resources/http/*.http`，照抄 `demo.http` 格式。

## 6. 智能体模块（zz-server-agent）约定

- `agent` 主表只保留通用字段（`code`/`name`/`type`/`description`/`avatar`/`config`/`saver_type`/`status`/`context`/`tenant_id`/`feature`/`ext`）。**模型相关参数不放主表列**，而是按形态（type）写入各自的 `*Config`，最终落库到 `agent.config` JSON 列。
- 需要本地大模型的形态（ReAct / LLM_ROUTING / Supervisor）继承 `AgentModelConfig`，统一承载：`systemPrompt`、`providerCode`、`modelCode`、`temperature`、`topP`；A2A 只透传 `systemPrompt`（不放 provider/model 字段）；SEQUENTIAL / FLOW / PARALLEL / LOOP 不承载任何模型字段。
- 新增"需要本地模型"的形态时，配置类应继承 `AgentModelConfig`，**不要**往 `agent` 表加列。
- 前端按 `web-options` 接口返回的 `types[].ext.fields` 动态渲染 config 表单；字段元数据由 `ConfigFieldUtils.getConfigFields(type.getConfigClass())` 反射生成，会向上遍历父类收集 `AgentModelConfig` 的继承字段。
- 涉及 `agent` 表结构变更时，遵循 §2 铁律 #12：打印 `ALTER TABLE` 迁移 DDL 保留存量数据。
- 技能 / 工具都只通过 `agent` 间接关联：`agent_skill`（`AgentSkill`）、`agent_tool`（`AgentTool`）；`Skill` 本身只携带 `context` 与若干内置工具（`read_skill` / shell / `run_python_code`），与 tool 无直接绑定关系。

## 7. 通用交互约定（新增/改造接口优先复用）

### 7.1 upsert 显式置空：`updateNullFields`

`updateById` 默认忽略 null 字段，前端要把字段「更新为空」时必须显式声明，**禁止用 `0` / `-1` 等哨兵值表达「清空」**。

- Controller 的 `XxxUpsert` 请求体增加 `List<String> updateNullFields`，并在 `toReq()` 中透传到 `Service.UpsertReq`。
- 属性名必须是实体字段的 **Java 属性名**（如 `leaderId`），统一用 `EntityColumnUtils.columnOf(Xxx.class, property)` 转列名；非法字段抛 `INVALID_PARAMS`，不允许把属性名直接拼进 SQL。
- 转换工具在 `dao-support-lib`（`io.zz.support.dao.support.mysql.EntityColumnUtils`），内部基于 `MybatisPlusConverterUtils.getFieldMapping` 的 property→column 白名单；实体上不要再定义 `columnOf`。配置类字段元数据同理统一走 `common-support-lib` 的 `ConfigFieldUtils.getConfigFields(configClass)`。
- `updateById` 之后单独执行一次 null 更新，并把结果并入 `isChanged`：

```java
isChanged = nonNullContent && updateById(entity);
// 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
    UpdateWrapper<Xxx> nullUpdater = Wrappers.<Xxx>update().eq("id", entity.getId());
    req.getUpdateNullFields().forEach(field -> nullUpdater.set(EntityColumnUtils.columnOf(Xxx.class, field), null));
    isChanged = update(nullUpdater) || isChanged;
}
```

- 前端约定：表单「清空」传 `updateNullFields: ['xxx']`，不传表示不修改；新增记录时无需传。

### 7.2 树查询：`TreeReq.rootId + direction`

所有树接口（`/xxx/tree`）的 `TreeReq extends ListReq` 统一支持按根节点取祖先 / 子孙：

```java
class TreeReq extends ListReq {
    @CriteriaField(ignore = true)
    Long rootId;
    /**
     * 根据rootId 查询该root的子孙或者祖先
     */
    @CriteriaField(ignore = true)
    TreeDirectionEnum direction;
}
```

规则：

1. `direction` 非空时 `rootId` 必填（`Zssert.checkNonNull`），且 root 必须存在（`ResultCode.INVALID_PARAMS`），否则直接报错。
2. `id_path` 统一为分号包裹、**含自身**的祖先链格式：`;1;2;`。
   - `ASCENDANT`（祖先）：`TreeUtils.pathToIds(root.getIdPath())` 拆出祖先链，再 `add(root.getId())`。
   - `DESCENDANTS`（子孙）：`id_path LIKE '%;rootId;%'`（一次 `like` 即可，不要用 `likeRight`，root 不一定在链路首位），再 `add(root.getId())` 兜底 `id_path` 为空的历史数据。
3. 得到的范围与请求里的 `ListReq.ids` 取交集（`retainAll`）后 `setIds`，为空直接返回空集合，保持既有过滤语义。
4. 构建树时固定写：`TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null)`。`direction` 模式传 `null` 让工具按「parentId 不在集合中」自动识别根，否则 root 节点会被丢掉。
5. 树节点 DTO 一律继承对应的 `XxxDTO`（不要继承 `Resource` 等无关实体），需要回填的扩展字段（如 `leader`）在 `list()` 回填后手动带到节点上：

```java
List<XxxTreeNodeDTO> nodes = list(req).stream()
        .map(e -> {
            XxxTreeNodeDTO node = converter.toTree(e);
            node.setLeader(e.getLeader());   // assemble 已回填，转换器按实体参数无法映射
            return node;
        })
        .toList();
return TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null);
```

6. 参考实现：`RoleServiceImpl#tree`、`OrgServiceImpl#tree`；树节点可复用 `TreeUtils.flatTree` 展平（节点需实现 `TreeUtils.TreeNode`）。
