# docs/vibe —— AI 上下文资产索引（agent / rules / skills）

本目录只维护「AI 编程上下文资产」的**索引与关联关系**，不复制规范正文。
规范正文的唯一真源仍在各子项目内（`io-zz-be/`、`io-zz-fe/`），此处重复正文会导致双份维护、必然漂移。

## 1. 三层模型

| 层 | 职责 | 制品形态 | 加载时机 |
| --- | --- | --- | --- |
| **Agent**（入口 / 编排） | 会话开始时被 AI 工具加载的**唯一入口**：说明项目是什么、不可违反的铁律、到哪去找细节 | `AGENT.md`（根目录 `agent.md` 只做导航） | 每个会话必加载 |
| **Rules**（约束） | 按主题拆分的强制性/按需规范，回答「必须怎么做」 | `.mdc`（带 frontmatter：`description` / `alwaysApply` / `enabled` / `globs` / `updatedAt`） | `alwaysApply: true` 始终加载；否则由 Agent 入口的索引按场景加载 |
| **Skills**（技能） | 可执行的「怎么做」制品：代码模板、脚手架步骤、验收清单 | `.tpl` / `SKILL.md` + 配套脚本 | 执行具体任务时按 Rules 指引取用 |

依赖方向单向：**Agent → Rules → Skills**。
Rules 不描述具体实现代码，Skills 必须满足 Rules 的验收清单；Agent 入口只允许出现「铁律 + 索引」，细节一律外链到 Rules / Skills。

## 2. 前后端关联矩阵

| 侧 | Agent 入口 | Rules 制品 | Skills 制品 | 是否已拆分独立规则文件 |
| --- | --- | --- | --- | --- |
| 前端 `io-zz-fe` | `io-zz-fe/AGENT.md` | 已从代码提炼通用规则 `docs/vibe/rules/fe/*.mdc`（4 条）；域特有细节仍内联于 AGENT.md §1–§9 | 已沉淀 `docs/vibe/skills/fe/zz-fe-module/`（标准模块脚手架）；其余以「参照文件」替代 | 否（规则/技能以 `docs/vibe` 为准） |
| 后端 `io-zz-be` | `io-zz-be/AGENT.md` | `docs/vibe/rules/be/*.mdc`（7 条） | `docs/vibe/skills/be/*.tpl`（10 个） | 是 |

导航链路：

```text
/agent.md（仓库根，仅项目路径与入口指针）
├── io-zz-fe/AGENT.md        ← 前端唯一入口（无 CLAUDE.md / .cursor / .vibe）
└── io-zz-be/AGENT.md        ← 后端唯一入口
    ├── CLAUDE.md                         → 指向 AGENT.md
    ├── .cursor/rules/zz-backend.mdc      → 指向 AGENT.md
    ├── docs/vibe/rules/be/*.mdc            → 详细规则（7 条）
    └── docs/vibe/skills/be/*.tpl             → 代码模板（10 个）
```

## 3. 目录职责

```text
docs/
├── adr/                         # 架构决策记录（含本套资产分层决策）
└── vibe/
    ├── README.md                # 本文件：三层模型 + 关联矩阵 + 维护规则
    ├── rules/
    │   ├── be/README.md         # 后端 7 条规则：加载方式、映射、漂移检查
    │   ├── fe/README.md         # 前端规则：章节映射、已沉淀通用规则清单
    │   └── fe/zz-fe-*.mdc        # 已从代码提炼的通用规则（core/api/page/detail-form）
    └── skills/
        ├── be/README.md         # 后端模板：模板 ↔ 规则 ↔ 验收项映射
        └── fe/README.md         # 前端技能现状与沉淀计划
        └── fe/zz-fe-module/      # 前端通用技能：标准模块脚手架（SKILL.md + .tpl 模板）
```

## 4. 维护规则（增删改时按顺序同步）

1. **先改真源**：后端改 `docs/vibe/rules/be、docs/vibe/skills/be` 与 `io-zz-be/AGENT.md`；前端改 `io-zz-fe/AGENT.md`。
2. **再改本目录**对应 README 的表格（规则清单、模板映射、状态列）。
3. **根 `/agent.md` 只改导航**，不写规范正文。
4. **涉及分层或归属策略变化**（例如把前端规则从内联拆成独立 `.mdc`）时，补一条 ADR，见 `docs/adr/README.md`。

## 5. 一致性检查清单

- [ ] 每个 Rule 都能在 Agent 入口的索引表里被找到（避免「有规则但 AI 不知道要读」）。
- [ ] `alwaysApply: true` 的规则只保留「任何任务都必须知道」的内容，否则会挤占上下文预算。
- [ ] Agent 入口与规则文件中引用的路径**真实存在**（历史漂移点见 `rules/be/README.md` §5）。
- [ ] Skill 模板的产出必须能通过对应 Rule 的验收清单。
- [ ] 新增规范先判断归属：约束→Rules，制品/步骤→Skills，索引→Agent。
