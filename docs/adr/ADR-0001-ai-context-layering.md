# ADR-0001 AI 上下文资产分层：agent / rules / skills

- 状态：已接受（决策 #2 关于「后端真源位置」已于 2026-10-23 被本仓库实际操作修订，见下方修订记录）
- 日期：2026-10-23
- 相关：`docs/vibe/`（真源 + 索引）、`io-zz-be/AGENT.md`、`io-zz-fe/AGENT.md`

### 修订记录

- 2026-10-23：将后端 `io-zz-be/.vibe/rules/*/RULE.mdc`（7 条）与 `io-zz-be/.vibe/templates/*.tpl`（10 个）**整体迁移**到 `docs/vibe/rules/be/` 与 `docs/vibe/skills/be/`，原 `io-zz-be/.vibe/` 目录已删除。因此后端规则/技能的**真源现在就是 `docs/vibe`**，不再是子项目内的 `.vibe`；决策 #2 中「后端真源留在子项目内」的表述据此作废。前端 `io-zz-fe` 自始至终没有 `.vibe` 目录，其规则仍内联在 `io-zz-fe/AGENT.md`。

## 背景

仓库里给 AI 编程工具（CodeBuddy / Cursor / Claude Code 等）用的上下文已经自然分化成三类，但只在 `io-zz-be` 侧成型，前端侧全内联，且两份入口文件之间存在失效引用，维护时无人知道该改哪里：

- **入口**：`/agent.md`（路径导航）、`io-zz-be/AGENT.md`、`io-zz-fe/AGENT.md`、`io-zz-be/CLAUDE.md`、`io-zz-be/.cursor/rules/zz-backend.mdc`。
- **规则**：`io-zz-be/.vibe/rules/*/RULE.mdc` 共 7 条（带 `alwaysApply` frontmatter）；前端 9 章规则全部内联在 `AGENT.md`。
- **技能**：`io-zz-be/.vibe/templates/*.tpl` 共 10 个代码模板；前端没有制品，靠 `AGENT.md` §7 的「参照文件优先级」隐式承担。

缺少统一的关联说明，导致：同一份规范出现多份入口、改了 `AGENT.md` 不会想到同步规则文件、工具适配层引用了已删除的 `AGENTS.md` 与 `demo` 包而无人发现。

## 决策

1. 明确三层资产及其职责边界，依赖方向单向：
   - **Agent**：每个会话必加载的唯一入口，只放「项目是什么 + 不可违反的铁律 + 到哪找细节」。
   - **Rules**：回答「必须怎么做」，按主题拆分，带 `alwaysApply` / `description` frontmatter；`alwaysApply: true` 仅限任何任务都必须知道的主题。
   - **Skills**：回答「用什么制品做」，即代码模板 / 脚手架步骤 / 验收清单，必须满足 Rules 的验收要求。
2. **规范正文真源**：后端规则与技能现位于 `docs/vibe/rules/be`、`docs/vibe/skills/be`（原 `io-zz-be/.vibe` 已迁移并删除）；入口 `io-zz-be/AGENT.md`、`io-zz-fe/AGENT.md` 仍为真源。本仓库 `docs/` 之外的其他地方（如旧的工具适配层）不得再承载/引用已删除的 `.vibe` 路径。
3. 关联关系按侧归档到 `docs/vibe/`：
   - `docs/vibe/README.md`：三层模型、前后端关联矩阵、维护流程、一致性检查清单。
   - `docs/vibe/rules/{be,fe}/README.md`：规则清单、加载时机、与 Agent 入口的章节映射、已知漂移。
   - `docs/vibe/skills/{be,fe}/README.md`：制品清单与「制品 ↔ 规则 ↔ 验收项」映射、待沉淀计划。
4. 策略性变更（分层、真源迁移、前端是否引入 `.vibe`）必须补 ADR，本目录为唯一记录点。
5. 工具适配层（`CLAUDE.md`、`.cursor/rules/*.mdc`）**只允许指向 `AGENT.md`**，不得承载规范正文，避免多份入口漂移。

## 后果

正向：

- 维护入口唯一：改规范 → 改真源 → 改 `docs/vibe` 对应表格，路径固定、可被 review 检查。
- 上下文预算可控：可据此评估「哪些规则该 alwaysApply、前端内联文件是否该拆」。
- 漂移显性化：失效引用、数量不一致等问题被记录为待修正项，而不是隐性技术债。

代价与约束：

- 多一步同步动作（真源 + 索引），需靠 review / 检查清单兜住。
- 前端目前仍是全量加载语义（`AGENT.md` 单文件），与后端的三层结构不对称；拆分需先具备 `io-zz-fe/.vibe/` 与工具适配入口，属后续工作。
- 文档本身可能滞后于代码，需在 CI 或 review 中抽查路径存在性。

## 备选方案

1. **把规范正文全部搬进 `docs/`**：阅读集中，但与子项目代码分离，AI 工具默认只加载子项目内文件，反而降低命中率；且正文双份必然漂移。已否决。
2. **只保留 `AGENT.md` 单文件（现状）**：零维护成本，但后端已有 7 条主题规则 + 10 个模板，回退会显著增加上下文体积与误用风险。已否决。
3. **全部收敛到 `AGENT.md` 并靠工具自动注入规则**：依赖具体工具的加载机制，换工具即失效。已否决。
