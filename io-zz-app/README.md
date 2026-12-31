# io-zz-app

io-zz 内部运营平台移动客户端：Expo SDK 58 + React Native 0.88 + TypeScript + Expo Router，适配 Android / iOS 手机与平板。支持与 Web 端一致的账号登录、EAS Update 热更新与受控原生能力，架构决策见 [ADR-0017](../docs/adr/ADR-0017-mobile-app-expo.md)。

## 本地开发

```shell
npm install
cp .env.example .env
npm start
```

`npm run android` / `npm run ios` 用模拟器启动；`npm run web` 可在浏览器预览。`npm run typecheck` 与 `npm run lint` 做静态检查。

## 环境变量

- `EXPO_PUBLIC_API_BASE_URL`：API 地址，随 JS bundle 热更新。本地直连 IAM 服务用 `http://<Mac IP>:8092`，走网关用 `http://<Mac IP>:8090`。
- `EXPO_PUBLIC_API_PREFIX`：走网关时填 `/iam`，直连 IAM 服务时留空（请求 `/auth`、`/mine`、`/agreement`）。
- `EXPO_PUBLIC_APP_CODE`：登录 `appCode`，与 FE 的 `VITE_APP_CODE`、`iam_app.code` 保持一致，当前为 `ops-console`。
- `EXPO_PUBLIC_CLIENT_VERSION`：登录/刷新请求携带的 `version`。
- `EXPO_PUBLIC_UPDATE_URL_LABEL`：设置页展示的更新源名称。
- `EAS_PROJECT_ID`：EAS 项目 ID，首次执行 `npx eas-cli init` 获取后替换占位值。
- `EXPO_UPDATE_URL`：自定义更新源，留空走 `https://u.expo.dev/<EAS_PROJECT_ID>`；切换后需重新出包。

后两项属于原生配置，应在 EAS 构建环境中注入，而不是依赖本地 `.env`。

## 登录

`app/login.tsx` 参考 Web 端实现三种登录方式：账号密码、手机号验证码、邮箱验证码。请求经 `src/services/auth.ts` 发往 IAM 网关，`appCode` 与 FE 共用 `ops-console`；登录前按 `appCode + LOGIN` 查询生效协议并需勾选同意（协议接口不可用时放行，与 FE 一致）。设备指纹按 Expo 设备信息生成并缓存在安全存储中。

令牌存 `expo-secure-store`，登录态由 `AuthContext` 管理，未登录访问主页面会重定向到 `/login`。登录成功后的 `/iam/mine` 用于展示账号信息；设置页可退出登录。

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
app/login.tsx         # 登录页（账号 / 手机号 / 邮箱）
app/(tabs)/           # 概览 / 原生能力 / 设置
src/components/       # 通用 UI
src/context/          # 登录态与热更新状态
src/hooks/            # 响应式断点
src/services/auth.ts  # IAM 登录 / 刷新 / 退出
src/services/agreement.ts # 登录协议
src/services/native/  # 原生能力适配层（设备 / 图片 / 安全存储）
src/services/update.ts# 热更新检查与下载
src/theme/            # 主题 token
modules/              # 本地 Expo Module（按需新增）
eas.json              # 构建 profile 与 channel 映射
app.config.ts         # 原生配置与更新源
```
