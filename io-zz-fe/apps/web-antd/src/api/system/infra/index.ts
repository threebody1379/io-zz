// infra 基础设施域（与 /system/infra/** 页面一一对应，目录结构同 views/system/infra）
// @description 对接本地 infra-server，请求走 /api/infra/** 代理到 http://localhost:8081：
//   请求路径以 /infra 开头（如 '/infra/oss/provider/page'），代理层剥掉 /api/infra 后转发 infra-server；
//   鉴权复用 uc 登录令牌（两服务共用 JWT secret，响应成功码统一 0000200）。
// 页面从 `#/api` 顶层统一取类型与函数。
// 注：OSS 服务商与桶为两个独立模块，分开维护（桶挂在服务商下，走 /infra/oss/provider/bucket/**）。

export * from './announce';
export * from './captcha';
export * from './config';
export * from './dict';
export * from './dts-task';
export * from './email';
export * from './foundation';
export * from './job-log';
export * from './mcs';
export * from './oplog';
export * from './oss';
export * from './region';
export * from './seqno';
export * from './short-url';
export * from './sms';
