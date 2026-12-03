# io-zz-app

io-zz 内部移动应用：Expo SDK 58 + React Native 0.88 + TypeScript + Expo Router，适配 Android / iOS 手机与平板。支持 EAS Update 热更新与受控原生能力，架构决策见 [ADR-0017](../docs/adr/ADR-0017-mobile-app-expo.md)。

## 本地开发

```shell
npm install
cp .env.example .env
npm start
```

`npm run android` / `npm run ios` 用模拟器启动；`npm run web` 可在浏览器预览。`npm run typecheck` 与 `npm run lint` 做静态检查。

## 环境变量

- `EXPO_PUBLIC_API_BASE_URL`：API 地址，随 JS bundle 热更新。
- `EXPO_PUBLIC_UPDATE_URL_LABEL`：设置页展示的更新源名称。
- `EAS_PROJECT_ID`：EAS 项目 ID，首次执行 `npx eas-cli init` 获取后替换占位值。
- `EXPO_UPDATE_URL`：自定义更新源，留空走 `https://u.expo.dev/<EAS_PROJECT_ID>`；切换后需重新出包。

后两项属于原生配置，应在 EAS 构建环境中注入，而不是依赖本地 `.env`。

## 构建与热更新

```shell
npm run build:development   # dev client，原生能力调试
npm run build:preview       # 内测包，channel = staging
npm run build:production    # 内测/企业分发包，channel = production
npm run update:staging      # 发布 JS 更新到 staging
npm run update:production   # 发布 JS 更新到 production
```

更新在启动时自动检查并下载；普通更新提示用户点击"重启生效"，metadata 中标记 `mandatory: true` 的更新会自动重启。回滚通过 EAS 发布上一版本 group 完成。

原生依赖、权限或 `app.config.ts` 原生字段变更时，必须提升 `app.config.ts` 的 `runtimeVersion` 并重新出包。

## 目录结构

```
app/                  # Expo Router 页面（概览 / 原生能力 / 设置）
src/components/       # 通用 UI
src/context/          # 热更新状态
src/hooks/            # 响应式断点
src/services/native/  # 原生能力适配层（设备 / 图片 / 安全存储）
src/services/update.ts# 热更新检查与下载
src/theme/            # 主题 token
modules/              # 本地 Expo Module（按需新增）
eas.json              # 构建 profile 与 channel 映射
app.config.ts         # 原生配置与更新源
```
