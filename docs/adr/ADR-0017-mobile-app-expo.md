# ADR-0017 内部移动应用 io-zz-app：Expo 单工程、EAS Update 热更新与受控原生能力

- 状态：已接受
- 日期：2026-12-03
- 相关：`io-zz-app/`、`agent.md`、`io-zz-fe/`、`io-zz-be/`

## 背景

仓库已有 `io-zz-fe`（Vue 3 + Vben Admin 管理后台）与 `io-zz-be`（Spring Boot 多模块后端），但浏览器形态无法覆盖现场作业场景：扫码、拍照、设备信息、通知、离线缓存与平板大屏适配都需要原生能力。现需新增一个内部应用，要求：

1. 一套代码同时适配 Android / iOS 的手机与平板；
2. 业务代码可热更新（不发安装包即可修复与迭代 JS/资源）；
3. 保留按需调用原生能力的通道，但不能用原生代码绑架日常迭代；
4. 内部应用，以企业内测/内部分发为主，不首发上架应用商店；
5. 国内网络环境下热更新服务不能成为单点故障。

团队现有前端技术栈是 TypeScript + Vue，React Native 有学习成本；Expo 的 managed workflow 可以屏蔽大部分原生工程，是降低入门与维护成本的关键前提。

## 决策

1. **工程边界**：新增顶层项目 `io-zz-app/`，与 `io-zz-be/`、`io-zz-fe/` 平级，独立 `package.json` 与锁文件，不并入 `io-zz-fe` 的 pnpm workspace。Metro/React Native 与 Vite/Vue 的依赖树和 hoist 要求不同，隔离可避免版本冲突；跨端复用仅限 API 契约与类型定义，不复用 UI 组件。包管理器采用 npm（Expo 官方工具链默认），避免 pnpm `node-linker` 带来的 Metro 解析问题。
2. **技术栈**：Expo SDK 58（React Native 0.88.1 / React 19.3.0）+ TypeScript strict + Expo Router（文件路由）；首版不引入重型 UI 组件库，使用 RN 原生组件 + 集中管理的主题 token。脚手架以 Expo 官方 `tabs` 模板为基线，保证 SDK 内部依赖版本一致。
3. **设备适配**：一套代码覆盖手机与平板；布局使用 `useWindowDimensions` 划分 compact（< 600dp）与 expanded（≥ 600dp）两档，统一处理 SafeArea、横竖屏与可折叠宽度变化；禁止在页面写死屏幕尺寸，平板布局差异封装在组件层（`src/components/`），路由页面在 `src/app/`。
4. **热更新**：采用 `expo-updates` + EAS Update。
   - `runtimeVersion` 显式固定为 `1.0.0`；任何原生依赖、原生代码或 `app.json` 原生字段变更都必须提升该值并重新打原生包，防止不兼容的 JS bundle 被下发到旧 runtime。
   - 渠道分 `production` / `staging` / `development`，与 `eas.json` 的 build profile 一一绑定；发布按 channel 灰度，不做跨渠道串包。
   - 启动时自动检查更新，同时提供手动检查入口；检查、下载、重启统一封装在 `src/services/update.ts`，页面不直接调用 `expo-updates`。强制更新由 update metadata 决定，回滚通过 EAS 发布上一版本 group 完成。
   - 更新地址从 `EXPO_UPDATE_URL` 环境变量注入，默认使用 EAS；国内可切换为自建静态更新服务（manifest + bundle 托管于 OSS/CDN）。该值属于原生配置，切换后必须重新出包。
   - 热更新只覆盖 JS 与资源；新增原生模块、权限声明、SDK 升级必须走原生包重新分发。
5. **原生能力**：分级使用，避免绑定具体模块。
   - 优先使用 Expo SDK 官方模块（首版为 `expo-image-picker`、`expo-secure-store`、`expo-device`，按需再引入 `expo-camera` 等），权限在调用点按需申请，拒绝时降级而非崩溃。
   - 官方模块不足时，用本地 Expo Module（`modules/`）+ `expo-dev-client` 开发调试，保持 managed workflow；`ios/`、`android/` 由 prebuild 生成，不入库、不手改。
   - 业务代码只能通过 `src/services/native/` 适配层访问原生能力，禁止在页面直接 import `expo-*`；适配层便于替换实现与单测 mock。
6. **后端集成**：API 地址由 `EXPO_PUBLIC_API_BASE_URL` 注入，登录态复用后端 IAM，token 存 `expo-secure-store`（不得存 AsyncStorage）；请求封装与错误信封语义对齐 web 端，避免后端维护两套契约。
7. **构建与分发**：EAS Build 产出 iOS / Android internal distribution 包用于内测与企业分发；原生能力调试使用 dev client。OTA 与原生包严格分层：JS 改动走 EAS Update，原生改动走 EAS Build + 重新安装。
8. **工程规范**：TypeScript strict、`npx expo lint`、与仓库一致的 AI 上下文入口（`io-zz-app/AGENT.md`），根目录 `agent.md` 登记新项目路径。

## 后果

正向：

- 移动端与现有 Web 后台解耦，Metro/Vite 依赖互不干扰；Expo 官方模板保证 SDK 依赖版本一致，升级路径清晰。
- JS 迭代可当天热更，原生出包只在必要时发生；渠道 + runtimeVersion 双重约束降低下发不兼容 bundle 的风险。
- 原生能力通过适配层隔离，页面代码可测、可替换；国内网络可通过自建更新源兜底。

代价与约束：

- 引入第二套前端工具链与 npm 锁文件，需要单独维护依赖升级（Expo SDK 大版本升级通常要求同步提升 React Native / React）。
- EAS Update 默认服务在境内可能不稳定，自建更新源需要额外运维（manifest 生成、bundle 上传、版本回滚）。
- 平板适配与横竖屏需要在每个页面验证，不能依赖 Web 端响应式经验直接套用。
- `runtimeVersion` 提升后旧包无法接收新 bundle，需确保内测用户重新安装。

## 备选方案

1. **在 `io-zz-fe` monorepo 内新增 app 包**：共享 pnpm 依赖与工具链，但 Metro 对 pnpm hoist 敏感，且 Vue/RN 依赖树混合会放大升级冲突。已否决。
2. **React Native CLI bare 工程**：原生自由度最高，但 iOS/Android 目录需入库维护，内部团队成本高，与「热更新优先」的目标不匹配。已否决。
3. **WebView 复用 Web 页面 + JS Bridge**：开发成本最低，但相机、扫码、离线与平板体验受限于 WebView，原生能力扩展困难。已否决。
4. **纯原生（Kotlin / Swift）双端开发**：体验与性能最佳，但需要两套代码与两套热更方案，内部团队规模不支持。已否决。
5. **App Center CodePush 类方案**：仅覆盖 JS 更新且服务可持续性不确定，无法与 Expo 原生运行时版本管理对齐。已否决。
