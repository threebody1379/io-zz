import { useAccessStore } from '@vben/stores';

import { baseRequestClient, requestClient } from '#/api/request';

import { getDeviceFingerprint } from '#/utils/fingerprint';

/**
 * uc-server（用户中心）对接常量
 */
/** 业务成功码 */
export const SUCCESS_CODE = '0000200';

/**
 * 应用编码：uc-server 登录/刷新请求必带的 appCode。
 * 从环境变量 VITE_APP_CODE 注入（见 .env），未配置时回退 console。
 */
export const APP_CODE = import.meta.env.VITE_APP_CODE || 'console';

/**
 * 客户端版本：登录/注册等鉴权请求携带的 version。
 * 读取 .env 的 VITE_APP_CLIENT_VERSION（不被 inject-metadata 插件覆盖，
 * 该插件仅 define 了 VITE_APP_VERSION 为 package.json 版本）。
 */
export const APP_CLIENT_VERSION: string =
  import.meta.env.VITE_APP_CLIENT_VERSION || '';

/**
 * 登录端 OS（对应 uc-server OsEnum）
 * @description 登录端平台取值字典，由发起端所属平台决定：
 * 当前登录/刷新令牌不再上报 ip/os（改由服务端从请求链路获取），此处保留枚举供展示/筛选等场景使用
 * - ANDROID 安卓
 * - IOS iOS
 * - WEB Web
 * - API 开放接口(服务端)
 * - HARMONYOS 鸿蒙
 * - WX_MINI_PROGRAM 微信小程序
 */
export const LOGIN_OS = {
  /** 安卓 */
  ANDROID: 'ANDROID',
  /** iOS */
  IOS: 'IOS',
  /** Web */
  WEB: 'WEB',
  /** 开放接口(服务端) */
  API: 'API',
  /** 鸿蒙 */
  HARMONYOS: 'HARMONYOS',
  /** 微信小程序 */
  WX_MINI_PROGRAM: 'WX_MINI_PROGRAM',
} as const;

export type LoginOs = (typeof LOGIN_OS)[keyof typeof LOGIN_OS];

export namespace AuthApi {
  /** 登录接口参数 */
  export interface LoginParams {
    password?: string;
    username?: string;
  }

  /** 邮箱登录接口参数 */
  export interface EmailLoginParams {
    /** 邮箱验证码 */
    code: string;
    /** 邮箱 */
    email: string;
  }

  /** 手机号登录接口参数 */
  export interface PhoneLoginParams {
    /** 短信验证码 */
    code: string;
    /** 手机号 */
    phone: string;
  }

  /** 账号密码注册接口参数 */
  export interface RegisterParams {
    /** 注册方式，固定 USERNAME_PASSWORD */
    action: string;
    /** 应用编码 */
    appCode: string;
    /** 设备指纹 */
    fingerprint: string;
    /** 邀请码（8位数字） */
    invitationCode: string;
    /** 密码 */
    password: string;
    /** 用户名 */
    username: string;
    /** 应用版本 */
    version: string;
  }

  /** 登录/刷新令牌接口返回值 */
  export interface LoginResult {
    accessToken: string;
    refreshToken: string;
    /** token 有效期（秒） */
    expiresIn?: number;
    userId?: number;
    username?: string;
    nickName?: string;
    avatar?: string;
    appCode?: string;
    /** 当前所属（直属/实线）部门 ID；单部门模型 */
    orgId?: number;
  }
}

/**
 * 账号密码登录
 * @description 请求 /auth/username/login，成功返回 accessToken/refreshToken 及用户概要
 */
export function loginApi(data: AuthApi.LoginParams) {
  return requestClient.post<AuthApi.LoginResult>('/uc/auth/username/login', {
    appCode: APP_CODE,
    fingerprint: getDeviceFingerprint(),
    password: data.password,
    username: data.username,
    version: APP_CLIENT_VERSION,
  });
}

/**
 * 账号密码注册
 * @description 请求 /uc/user/register，入参 appCode / version / fingerprint /
 * action(固定 USERNAME_PASSWORD) / username / password / invitationCode(8位邀请码)；version 统一使用 APP_CLIENT_VERSION，
 * 成功无业务响应体，失败由请求层拦截器统一提示。
 */
export function registerApi(data: {
  password: string;
  username: string;
  invitationCode: string;
}) {
  return requestClient.post<void>('/uc/user/register', {
    action: 'USERNAME_PASSWORD',
    appCode: APP_CODE,
    fingerprint: getDeviceFingerprint(),
    invitationCode: data.invitationCode,
    password: data.password,
    username: data.username,
    version: APP_CLIENT_VERSION,
  });
}

/**
 * 发送邮箱登录验证码
 * @description 请求 /auth/email/captcha/send，入参 appCode / version / fingerprint / email；
 * 无业务响应体（成功即已发送），失败由请求层拦截器统一提示
 */
export function sendEmailCaptchaApi(email: string) {
  return requestClient.post<void>('/uc/auth/email/captcha/send', {
    appCode: APP_CODE,
    email,
    fingerprint: getDeviceFingerprint(),
    version: APP_CLIENT_VERSION,
  });
}

/**
 * 发送手机号登录短信验证码
 * @description 请求 /auth/phone/captcha/send，入参 appCode / version / fingerprint / phone；
 * 无业务响应体（成功即已发送），失败由请求层拦截器统一提示
 */
export function sendPhoneCaptchaApi(phone: string) {
  return requestClient.post<void>('/uc/auth/phone/captcha/send', {
    appCode: APP_CODE,
    fingerprint: getDeviceFingerprint(),
    phone,
    version: APP_CLIENT_VERSION,
  });
}

/**
 * 邮箱验证码登录
 * @description 请求 /auth/email/login，入参 appCode / version / fingerprint / email / code；
 * 成功返回与账号密码登录一致的 accessToken/refreshToken 及用户概要
 */
export function emailLoginApi(data: AuthApi.EmailLoginParams) {
  return requestClient.post<AuthApi.LoginResult>('/uc/auth/email/login', {
    appCode: APP_CODE,
    code: data.code,
    email: data.email,
    fingerprint: getDeviceFingerprint(),
    version: APP_CLIENT_VERSION,
  });
}

/**
 * 手机号验证码登录
 * @description 请求 /auth/phone/login，入参 appCode / version / fingerprint / phone / code；
 * 成功返回与账号密码登录一致的 accessToken/refreshToken 及用户概要
 */
export function phoneLoginApi(data: AuthApi.PhoneLoginParams) {
  return requestClient.post<AuthApi.LoginResult>('/uc/auth/phone/login', {
    appCode: APP_CODE,
    code: data.code,
    fingerprint: getDeviceFingerprint(),
    phone: data.phone,
    version: APP_CLIENT_VERSION,
  });
}

/**
 * 刷新 accessToken
 * @description 请求 /auth/refresh（baseRequestClient 不带鉴权头，避免刷新时被认证拦截器递归拦截）
 */
export async function refreshTokenApi(refreshToken: string) {
  // baseRequestClient 未注册响应拦截器，返回的是 AxiosResponse，data 为 uc-server 统一响应体
  const response = await baseRequestClient.post<{
    data: {
      code: string;
      data: AuthApi.LoginResult;
      msg?: null | string;
    };
  }>('/uc/auth/refresh', {
    appCode: APP_CODE,
    fingerprint: getDeviceFingerprint(),
    refreshToken,
    version: APP_CLIENT_VERSION,
  });

  const body = response.data;
  if (!body || body.code !== SUCCESS_CODE || !body.data?.accessToken) {
    throw new Error(body?.msg || '刷新令牌失败，请重新登录');
  }
  return body.data;
}

/**
 * 退出登录
 * @description 调用 POST /mine/logout 关闭服务端会话；本地登录态由调用方（authStore.logout）清理，
 * 无论接口成败都会继续（调用方已 try/catch 兜底）。
 * 走 baseRequestClient 手动携带 token：避开 requestClient 的认证拦截器——
 * token 异常时不触发自动刷新/重新认证递归，登出流程只关闭会话、无需重放原请求。
 */
export async function logoutApi() {
  const accessToken = useAccessStore().accessToken;
  // 本地已无 token（如令牌失效被动登出路径）时无需再请求服务端
  if (!accessToken) {
    return;
  }
  await baseRequestClient.post(
    '/uc/mine/logout',
    {},
    {
      headers: {
        Authorization: `Bearer ${accessToken}`,
      },
    },
  );
}
