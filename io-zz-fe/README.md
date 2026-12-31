# io-zz-fe

基于 **Vue Vben Admin 5** 的前端 monorepo 工程（pnpm workspace + Turbo）。核心应用为 `apps/web-antd`，对接后端 `io-zz-be` 的多套独立服务（iam / infra / agent），提供IAM、基础设施与 AI 智能体（Agent / RAG）等管理后台界面。

> 页面结构与 API 编码规范见 [`apps/web-antd`](./apps/web-antd) 下的 [`AGENT.md`](./AGENT.md)（AI 编程工具会在会话开始时自动加载）。

## 特性

- **Vue 3 + TypeScript**：`<script setup lang="ts">` 组合式 API，类型安全。
- **Vben Admin 5 全家桶**：`@vben/*` 统一封装（请求、布局、权限、偏好、国际化、组件等）。
- **Ant Design Vue 4** 组件库 + **Tailwind CSS 4** 原子化样式。
- **Monorepo**：`apps`（应用）/ `packages`（公共包）/ `internal`（内部库）/ `scripts`（脚本）分层管理，Turbo 编排构建与任务。
- **开发代理**：Vite dev server 内置代理，将 `/api/iam`、`/api/infra`、`/api/agent` 转发到本地后端（8092 / 8091 / 8093）。
- **规范化工具链**：ESLint / OxLint / StyleLint / cspell / lefthook / commitlint，统一代码风格与提交规范。

## 技术栈

| 分类 | 组件 |
| --- | --- |
| 框架 | Vue 3.5、TypeScript 6、Vite 8 |
| UI | Ant Design Vue 4、Tailwind CSS 4、Naive UI / Element Plus（包内可选） |
| 工程 | pnpm 11、Turbo 2、Vue Router 5、Pinia 4、Vue I18n 11 |
| 质量 | ESLint 10、OxLint、StyleLint、cspell、lefthook、commitlint（czg） |

## 环境要求

- **Node.js**：`^22.18.0 || ^24.12.0`
- **pnpm**：`>= 11.0.0`（仓库已通过 `preinstall` 强制使用 pnpm）

## 快速开始

```shell
# 1. 安装依赖（postinstall 会执行 workspace 内 stub 等初始化）
pnpm install

# 2. 启动开发服务器（默认端口 5666）
pnpm dev

# 3. 构建生产包
pnpm build

# 4. 预览构建产物
pnpm preview
```

> 仅构建指定应用：`pnpm --filter @vben/web-antd run dev` / `pnpm --filter @vben/web-antd run build`。

## 项目结构

```
io-zz-fe
├── apps/
│   └── web-antd/          # 核心后台应用（端口 5666）
├── packages/              # 公共包：@core（base/ui-kit/forward）、effects、business
├── internal/              # 内部库：lint 配置、vite 配置、tsconfig 等工程化配置
├── scripts/               # 构建 / 清理 / 部署脚本
├── pnpm-workspace.yaml    # workspace 包范围与 catalog 版本目录
├── turbo.json             # Turbo 任务编排
└── package.json           # 根脚本（dev / build / lint / test ...）
```

## 环境变量

环境文件位于 `apps/web-antd/`：

- `.env`：应用级公共配置（标题、应用编码、命名空间、store 加密密钥等）。
- `.env.development`：开发环境（端口 `VITE_PORT=5666`、接口前缀 `VITE_GLOB_API_URL=/api`、关闭 Nitro Mock）。
- `.env.production`：生产环境。
- `.env.analyze`：构建产物分析。

常用变量：

| 变量 | 说明 | 默认 |
| --- | --- | --- |
| `VITE_PORT` | 开发服务器端口 | `5666` |
| `VITE_GLOB_API_URL` | 接口地址前缀 | `/api` |
| `VITE_APP_CODE` | 应用编码（对应后端 iam 的 appCode，登录/刷新必带） | `ops-console` |
| `VITE_NITRO_MOCK` | 是否开启本地 Mock | `false` |

## 后端代理

开发期 Vite 通过 `apps/web-antd/vite.config.ts` 内置代理转发接口（同源规避 CORS）：

| 前端前缀 | 后端地址 |
| --- | --- |
| `/api/iam` | `http://localhost:8092`（iam-server） |
| `/api/infra` | `http://localhost:8091`（infra-server） |
| `/api/agent` | `http://localhost:8093`（agent-server） |

> 启动前端前请先启动对应后端服务（见 [`../io-zz-be`](../io-zz-be) 的 README）。

## 代码规范

- 中文注释，antfu 风格（import 排序由 oxlint/eslint 保证）。
- 提交使用 `pnpm commit`（czg / commitlint 规范）。
- 校验：`pnpm lint`、`pnpm check`（类型/依赖/循环依赖/cspell）。

## 相关链接

- 后端工程：[`../io-zz-be`](../io-zz-be)
- 根目录导航：[`../agent.md`](../agent.md)

## License

MIT（见仓库根目录 LICENSE）。基于 [vue-vben-admin](https://github.com/vbenjs/vue-vben-admin) 二次开发。
