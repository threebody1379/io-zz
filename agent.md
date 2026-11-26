# 项目导航（agent.md）

本仓库为 monorepo，包含前端与后端两个子项目。

## 项目路径

- 前端（Frontend）：`io-zz-fe/`
  - 技术栈：Vue 3 + TypeScript（Vben Admin 风格），pnpm workspace + turbo
  - 应用入口：`io-zz-fe/apps/`，内部库：`io-zz-fe/internal/`，公共包：`io-zz-fe/packages/`
  - 子项目说明详见 `io-zz-fe/AGENT.md`

- 后端（Backend）：`io-zz-be/`
  - 技术栈：Java + Spring Boot（Maven 多模块）
  - 主要模块：
    - `io-zz-be/zz-gateway/`：网关
    - `io-zz-be/zz-server-agent/`：业务服务（agent）
    - `io-zz-be/zz-server-infra/`：基础设施服务
    - `io-zz-be/zz-server-iam/`：IAM 服务
    - `io-zz-be/zz-server-report/`：报表服务（润乾 SPL 计算引擎）
    - `io-zz-be/zz-support-libs/`：公共依赖库
    - `io-zz-be/zz-dependencies/`：依赖管理
  - 子项目说明详见 `io-zz-be/AGENT.md`

## 说明

- 根目录仅做项目聚合与路径定义，具体规范以各子项目内的 `AGENT.md` 为准。
- 多租户隔离以 `tenant_id` 为准（`TenantHandler` / `DataIsolationContext`）；`store_id` 只是履约门店（主数据 `md_store.id`，线下门店为 `storeType=OFFLINE`），不参与租户隔离。
