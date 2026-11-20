/**
 * 该文件可自行根据业务逻辑进行调整
 */
import type { RequestClientOptions } from '@vben/request';

import { useAppConfig } from '@vben/hooks';
import { preferences } from '@vben/preferences';
import {
  defaultResponseInterceptor,
  errorMessageResponseInterceptor,
  RequestClient,
} from '@vben/request';
import { useAccessStore } from '@vben/stores';

import { message } from 'ant-design-vue';

import { useAuthStore } from '#/store';

import { refreshTokenApi } from './auth';

/**
 * iam-server 返回约定：
 * - 成功：HTTP 200，业务码 0000200
 * - 失败：HTTP 200 + 非 0000200 业务码，msg 为错误描述（如 0021206 用户名或密码错误）
3 * - 令牌异常：业务码 0004001，msg 区分两种：
 *   TOKEN_INVALID（令牌无效）→ 跳转登录页；TOKEN_EXPIRED（令牌已过期）→ /auth/refresh 自动刷新
 */
const SUCCESS_CODE = '0000200';

/** 令牌无效/过期业务码（相当于 HTTP 401） */
const AUTH_FAIL_CODE = '0004001';

const { apiURL } = useAppConfig(import.meta.env, import.meta.env.PROD);

function createRequestClient(baseURL: string, options?: RequestClientOptions) {
  const client = new RequestClient({
    ...options,
    baseURL,
  });

  /**
   * 重新认证逻辑
   */
  async function doReAuthenticate() {
    console.warn('Access token or refresh token is invalid or expired. ');
    const accessStore = useAccessStore();
    const authStore = useAuthStore();
    accessStore.setAccessToken(null);
    accessStore.setRefreshToken(null);
    if (
      preferences.app.loginExpiredMode === 'modal' &&
      accessStore.isAccessChecked
    ) {
      accessStore.setLoginExpired(true);
    } else {
      await authStore.logout();
    }
  }

  /**
   * 刷新 token 逻辑
   * @description 使用本地保存的 refreshToken 调用 /auth/refresh 换取新令牌
   */
  async function doRefreshToken() {
    const accessStore = useAccessStore();
    const refreshToken = accessStore.refreshToken;
    if (!refreshToken) {
      throw new Error('No refresh token found, please login again.');
    }
    const loginResult = await refreshTokenApi(refreshToken);
    const newToken = loginResult.accessToken;
    accessStore.setAccessToken(newToken);
    if (loginResult.refreshToken) {
      accessStore.setRefreshToken(loginResult.refreshToken);
    }
    return newToken;
  }

  function formatToken(token: null | string) {
    return token ? `Bearer ${token}` : null;
  }

  /**
   * 判断令牌是否“无效”（应直接重新登录，而不是尝试刷新）
   * @description iam-server 中 0004001 同时用于
   * TOKEN_INVALID（令牌无效）/ TOKEN_EXPIRED（令牌已过期），二者通过 msg 区分：
   * - 令牌无效：刷新无意义，直接重新登录
   * - 令牌已过期：调用 /auth/refresh 自动续期后重放原请求
   */
  function isTokenInvalid(error: any): boolean {
    // HTTP 401 表示凭据缺失/无效，视为令牌无效
    if (error?.response?.status === 401) {
      return true;
    }
    const msg = error?.response?.data?.msg ?? '';
    return /无效|invalid/i.test(msg);
  }

  /**
   * 认证拦截器
   * @description iam-server 认证失败（HTTP 401 或业务码 0004001）时的分流处理：
   * 1. 令牌无效（msg 含“无效”，或 HTTP 401）→ 跳转登录页；
   * 2. 令牌已过期 → 调用 /auth/refresh 刷新令牌（返回结果同登录，取新 accessToken/refreshToken），
   *    成功后重放原请求；刷新失败则跳转登录页。
   */
  async function authFailureRejected(error: any) {
    const { config, response } = error;

    // 仅对“认证失败”类错误做处理，其余错误直接抛出
    const isAuthFailure =
      response?.status === 401 || response?.data?.code === AUTH_FAIL_CODE;
    if (!isAuthFailure) {
      throw error;
    }

    // 令牌无效：刷新令牌没有意义，直接重新登录
    if (isTokenInvalid(error)) {
      console.warn('Access token is invalid, redirecting to login page.');
      await doReAuthenticate();
      throw error;
    }

    // 未启用刷新令牌功能或已经是重试请求，直接重新认证
    if (!preferences.app.enableRefreshToken || config.__isRetryRequest) {
      await doReAuthenticate();
      throw error;
    }

    // 已有请求正在刷新令牌，将当前请求放入队列等待新令牌
    if (client.isRefreshing) {
      return new Promise((resolve) => {
        client.refreshTokenQueue.push((newToken: string) => {
          config.headers.Authorization = formatToken(newToken);
          resolve(client.request(config.url, { ...config }));
        });
      });
    }

    // 标记开始刷新 token
    client.isRefreshing = true;
    // 标记当前请求为重试请求，避免无限循环
    config.__isRetryRequest = true;

    try {
      const newToken = await doRefreshToken();

      // 处理队列中的请求
      client.refreshTokenQueue.forEach((callback) => callback(newToken));
      // 清空队列
      client.refreshTokenQueue = [];

      return client.request(error.config.url, { ...error.config });
    } catch (refreshError) {
      // 如果刷新 token 失败，处理错误（如强制登出或跳转登录页面）
      client.refreshTokenQueue.forEach((callback) => callback(''));
      client.refreshTokenQueue = [];
      console.error('Refresh token failed, please login again.');
      await doReAuthenticate();

      throw refreshError;
    } finally {
      client.isRefreshing = false;
    }
  }

  // 请求头处理
  client.addRequestInterceptor({
    fulfilled: async (config) => {
      const accessStore = useAccessStore();

      config.headers.Authorization = formatToken(accessStore.accessToken);
      config.headers['Accept-Language'] = preferences.app.locale;
      return config;
    },
  });

  // 处理返回的响应数据格式
  client.addResponseInterceptor(
    defaultResponseInterceptor({
      codeField: 'code',
      dataField: 'data',
      successCode: SUCCESS_CODE,
    }),
  );

  // token 过期的处理（iam-server 通过业务码标识认证失败）
  client.addResponseInterceptor({
    rejected: authFailureRejected,
  });

  // 通用的错误处理,如果没有进入上面的错误处理逻辑，就会进入这里
  client.addResponseInterceptor(
    errorMessageResponseInterceptor((msg: string, error) => {
      // 这里可以根据业务进行定制,你可以拿到 error 内的信息进行定制化处理，根据不同的 code 做不同的提示，而不是直接使用 message.error 提示 msg
      // iam-server 业务错误信息统一在响应体的 msg 字段
      const responseData = error?.response?.data ?? {};
      const errorMessage =
        responseData?.msg ?? responseData?.error ?? responseData?.message ?? '';
      // 如果没有错误信息，则会根据状态码进行提示
      message.error(errorMessage || msg);
    }),
  );

  return client;
}

export const requestClient = createRequestClient(apiURL, {
  responseReturn: 'data',
});

export const baseRequestClient = new RequestClient({ baseURL: apiURL });
