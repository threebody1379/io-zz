# io-zz-app 项目约定

内部移动应用：Expo SDK 58 + React Native 0.88 + TypeScript + Expo Router，一套代码适配 Android / iOS 手机与平板。架构决策见 [`../docs/adr/ADR-0017-mobile-app-expo.md`](../docs/adr/ADR-0017-mobile-app-expo.md)。

## 铁律

- `app/**` 页面不得直接 import `expo-*` 原生模块；统一走 `src/services/native/` 适配层。
- 新增/升级原生依赖、权限声明或 `app.config.ts` 原生字段：必须提升 `app.config.ts` 中的 `runtimeVersion`，重新打原生包；仅 JS / 资源改动才走 EAS Update。
- `ios/`、`android/` 由 Expo prebuild 生成，不入库、不手改；原生代码放 `modules/` 并通过 dev client 调试。
- 热更新检查/下载/重启只能经 `src/context/UpdateContext.tsx` 与 `src/services/update.ts`；页面不直接调用 `expo-updates`。
- 所有页面必须包在 `src/components/Screen.tsx` 内；布局差异通过 `src/hooks/useResponsive.ts` 的 compact / expanded 断点处理，禁止写死屏幕尺寸。
- token 与设备指纹只能存 `expo-secure-store`，不得存 AsyncStorage 或明文文件。
- 登录 `appCode` 必须与 FE 的 `VITE_APP_CODE`、`iam_app.code` 及 `zz_infra.dict.code` 保持一致（当前 `ops-console`）；改名需同步四处。
- 路径别名 `@/*` 指向项目根目录；新增环境变量若需热更新生效，必须使用 `EXPO_PUBLIC_` 前缀。

## 目录

- `app/`：Expo Router 路由与页面
- `src/components/`：通用 UI 组件
- `src/context/`：跨页面状态（登录态、热更新）
- `src/hooks/`：通用 Hook
- `src/services/auth.ts`：IAM 登录 / 刷新 / 退出
- `src/services/agreement.ts`：登录协议查询
- `src/services/device-fingerprint.ts`：设备指纹
- `src/services/native/`：原生能力适配层
- `src/services/update.ts`：热更新检查与下载
- `src/theme/`：主题 token
- `modules/`：本地 Expo Module（按需新增）
