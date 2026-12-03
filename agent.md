# 项目导航（agent.md）

本仓库为 monorepo，包含前端、后端与移动应用三个子项目。

## 项目路径

- 前端（Frontend）：`io-zz-fe/`
  - 技术栈：Vue 3 + TypeScript（Vben Admin 风格），pnpm workspace + turbo
  - 应用入口：`io-zz-fe/apps/`，内部库：`io-zz-fe/internal/`，公共包：`io-zz-fe/packages/`
  - 子项目说明详见 `io-zz-fe/AGENT.md`

- 移动应用（App）：`io-zz-app/`
  - 技术栈：Expo SDK 58 + React Native + TypeScript + Expo Router，npm 独立工程
  - 一套代码适配 Android / iOS 手机与平板；EAS Update 热更新，原生能力通过 `src/services/native/` 适配层访问
  - 内部运营平台 appCode 为 `ops-console`，与 FE `VITE_APP_CODE` 及 IAM `iam_app.code` 一致
  - 子项目说明详见 `io-zz-app/AGENT.md`，架构决策见 `docs/adr/ADR-0017-mobile-app-expo.md`

- 后端（Backend）：`io-zz-be/`
  - 技术栈：Java + Spring Boot（Maven 多模块）
  - 主要模块：
    - `io-zz-be/zz-gateway/`：网关
    - `io-zz-be/zz-server-agent/`：业务服务（agent）
    - `io-zz-be/zz-server-infra/`：基础设施服务
    - `io-zz-be/zz-server-uc/`：用户中心服务
    - `io-zz-be/zz-server-report/`：报表服务（润乾 SPL 计算引擎）
    - `io-zz-be/zz-support-libs/`：公共依赖库
    - `io-zz-be/zz-dependencies/`：依赖管理
  - 子项目说明详见 `io-zz-be/AGENT.md`

## 本地调试启动约定（必须遵守）

后端基础模块固定为 `iam`、`infra`、`mdm`（登录鉴权 / 基础设施 / 主数据），业务模块调试时这 3 个必须同时启动；前端使用 pnpm 启动。用户说“调试 <模块>”时，直接按下面模板启动，无需再确认：

```shell
# 后端：3 个基础模块 + 目标模块（在 io-zz-be/ 下执行）
cd io-zz-be
./run-modules.sh iam infra mdm <模块>   # 如 sns / wms；jar 缺失时脚本会自动 mvn 构建
```

```shell
# 前端：始终启动（在 io-zz-fe/ 下执行，首次先 pnpm install）
cd io-zz-fe
pnpm dev                              # 开发服务器 http://localhost:5666
```

示例：

- 调试 `sns`：`./run-modules.sh iam infra mdm sns` + `pnpm dev`（SNS 服务 8101，Vite 代理 `/api/sns`）。
- 调试 `wms`：`./run-modules.sh iam infra mdm wms` + `pnpm dev`（WMS 服务 8099，Vite 代理 `/api/wms`）。

辅助命令：`./run-modules.sh status [模块...]` 查状态（不带模块查全部），`./run-modules.sh stop [模块...]` 停止（不带模块停全部）。日志位于 `io-zz-be/zz-server-<模块>/server/nohup-<模块>.log`。

## 说明

- 根目录仅做项目聚合与路径定义，具体规范以各子项目内的 `AGENT.md` 为准。
- 多租户隔离以 `store_id` 充当 `tenant_id`（门店 = 租户）。
