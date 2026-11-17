# 后端规则（io-zz-be）—— 清单与加载关系

真源：`docs/vibe/rules/be/*.mdc`（7 条）+ 入口 `io-zz-be/AGENT.md`。
本文件只记录**规则清单、加载方式、与 Agent / Skill 的关联**，规则正文请直接打开真源。

## 1. Agent 关联链路

| 角色 | 文件 | 作用 |
| --- | --- | --- |
| 全局导航 | `/agent.md` | 只定义项目路径，指向子项目入口 |
| **唯一入口** | `io-zz-be/AGENT.md` | 项目定位、13 条不可违反铁律（§2）、规则索引表（§3）、加密 / 本地验证 / agent 模块 / 通用交互约定（§4–§7） |
| 工具适配 | `io-zz-be/CLAUDE.md` | Claude Code 入口，指向 `AGENT.md` + `docs/vibe/rules/be` + `docs/vibe/skills/be` |
| 工具适配 | `io-zz-be/.cursor/rules/zz-backend.mdc` | Cursor 入口（`alwaysApply: true`，`globs: zz-server-infra/**/*.java`、`zz-support-libs/**/*.java`）→ 指向 `AGENT.md` |
| 规则正文 | `docs/vibe/rules/be/<主题>.mdc` | 主题化详细规范 |
| 技能制品 | `docs/vibe/skills/be/*.tpl` | 见 `docs/vibe/skills/be/README.md` |

`AGENT.md` 是唯一入口，`CLAUDE.md` 与 `.cursor/rules/zz-backend.mdc` 都只是**指向它的适配层**，不承载正文——改规范只改 `AGENT.md` 与 `RULE.mdc`。

## 2. 规则清单

| 规则目录 | frontmatter `description`（摘要） | `alwaysApply` | 行数 | 何时读 |
| --- | --- | --- | --- | --- |
| `zz-core` | 技术栈、模块职责、包结构、通用编码约定 | **true** | 66 | 任何 Java 代码（含版本/依赖约束、Jackson 3.x 包名） |
| `zz-pitfalls` | 已踩过的坑，写/改代码时必须规避 | **true** | 82 | 任何时候（MapStruct builder 丢字段、非法 SQL 等血泪清单） |
| `zz-architecture` | 分层架构、包结构、类职责与调用方向 | false | 80 | 新增模块、调整目录 |
| `zz-persistence` | Entity / Mapper / 查询条件 / 分页 / 特性位 / 批量操作 | false | 219 | 建表、写查询、写分页、写统计 |
| `zz-service-event` | Service 实现、upsert 标准流程、操作人、事件收发 | false | 196 | 写 upsert、发事件、写消费者 |
| `zz-web-api` | Controller、参数校验、`WebOperator`、`@HttpExchange`、`.http` 自测 | false | 169 | 写接口、DTO、服务间契约 |
| `zz-new-module` | 一次性生成完整模块：文件清单、模板索引、验收清单 | false | 83 | 整模块脚手架（同时是 Skills 的执行编排） |

要点：`alwaysApply: true` 仅 2 条（`zz-core`、`zz-pitfalls`），其余按需加载——**新增规则默认不要设 true**，改为在 `AGENT.md` §3 索引表中登记触发场景。

## 3. 与 Agent 入口的映射（`AGENT.md` §2 / §3）

| `AGENT.md` 章节 | 内容 | 对应规则 |
| --- | --- | --- |
| §2 铁律 1–13 | 模板优先、分层不越级、构造器注入、POST + body、请求模型内部类、`WebOperator`、limit 防全表、`nonNullContent`、变更发事件、`Zssert`、统计按需（默认不生成，需要时走 `SimpleStatHelper`）、`ALTER TABLE` 迁移、`BusinessException` | 分散在 `zz-architecture` / `zz-persistence` / `zz-service-event` / `zz-web-api` |
| §3 索引表 | 主题 → 规则文件 → 触发场景 | 除 `zz-core` 外的全部规则 |
| §4 `@EncryptField` | 加密由拦截器统一处理、确定性加密、密文长度、密钥配置 | `zz-persistence` |
| §5 本地验证 | 依赖环境、`mvn -o -q -pl zz-server-infra/server -am compile`、`.http` 自测 | `zz-web-api` / `zz-new-module` |
| §6 agent 模块约定 | `agent.config` JSON、`AgentModelConfig` 继承、`agent_skill`/`agent_tool` | `zz-service-event` / `zz-persistence` |

## 4. 规则与技能（模板）的关联

规则描述约束，模板给出制品，二者按主题一一对应，详见 `docs/vibe/skills/be/README.md` §1。
`zz-new-module` 是唯一的「编排型规则」：它本身不写代码规范，而是规定**执行顺序 + 取哪些模板 + 验收清单**，属于 Rules 与 Skills 的衔接点。

## 5. 已知漂移（待修正，改动前先确认）

| # | 位置 | 现状 | 建议 |
| --- | --- | --- | --- |
| 1 | `.cursor/rules/zz-backend.mdc`、`CLAUDE.md` | 引用 `../../AGENTS.md`，仓库中实际文件为 `AGENT.md`（无 `AGENTS.md`） | 链接改为 `AGENT.md` |
| 2 | 同上两文件 | 引用范式代码 `zz-server-infra/server/src/main/java/io/zz/infra/demo/`，该包已不存在 | 删除该指引，统一以 `docs/vibe/skills/be` 为唯一范式 |
| 3 | `.cursor/rules/zz-backend.mdc` | 写「10 条铁律」，`AGENT.md` §2 已扩到 13 条 | 去掉数量表述，改为「见 AGENT.md §2」 |
| 4 | `AGENT.md` §3 索引表 | 未登记 `zz-core`（虽然它 `alwaysApply: true`） | 表中补一行，便于人工核对 |
| 5 | 根 `/agent.md`、`io-zz-be/AGENT.md` §1、`io-zz-be/README.md` | 模块列表缺 `zz-server-flow`（已存在于 `pom.xml`，前端 §9 已对接 flow-server） | 补模块与职责 |
| 6 | `zz-new-module`「11 个代码模板」 | `docs/vibe/skills/be` 实际 10 个 `.tpl`（列表本身也是 10 个） | 数量改为 10 |

## 6. 新增 / 修改规则的步骤

1. 判断是否属于既有主题；是则改对应 `RULE.mdc`，否则新建 `docs/vibe/rules/be/zz-<主题>/RULE.mdc`。
2. frontmatter 至少填写 `description`、`alwaysApply`（默认 false）、`enabled: true`、`updatedAt`。
3. 在 `io-zz-be/AGENT.md` §3 索引表登记：主题 / 文件路径 / 什么时候读。
4. 若规则带制品（模板），同步更新 `docs/vibe/skills/be` 与本目录 §4 的关联说明。
5. 同步 `docs/vibe/rules/be/README.md` §2 清单的 alwaysApply / 行数。
