import { env } from '@/src/config/env';
import { apiFetch } from '@/src/services/api';
import { getDeviceFingerprint } from '@/src/services/device-fingerprint';

export interface LoginResult {
  accessToken: string;
  refreshToken: string;
  expiresIn?: number;
  userId?: number;
  accountName?: string;
  domainType?: 'EMPLOYEE';
  domainId?: number;
  nickName?: string;
  avatar?: string;
  appCode?: string;
}

export interface MineAccount {
  accountName?: string;
  nickName?: string;
  realName?: string;
  avatar?: string;
  roles?: string[];
}

async function authRequest<T>(path: string, extra: Record<string, unknown>) {
  return apiFetch<T>(
    path,
    {
      method: 'POST',
      body: JSON.stringify({
        appCode: env.appCode,
        fingerprint: await getDeviceFingerprint(),
        version: env.clientVersion,
        ...extra,
      }),
    },
    { skipAuth: true },
  );
}

export function usernameLogin(username: string, password: string) {
  return authRequest<LoginResult>('/auth/username/login', { username, password });
}

export function sendPhoneCaptcha(phone: string) {
  return authRequest<void>('/auth/phone/captcha/send', { phone });
}

export function phoneLogin(phone: string, code: string) {
  return authRequest<LoginResult>('/auth/phone/login', { phone, code });
}

export function sendEmailCaptcha(email: string) {
  return authRequest<void>('/auth/email/captcha/send', { email });
}

export function emailLogin(email: string, code: string) {
  return authRequest<LoginResult>('/auth/email/login', { email, code });
}

export function refreshToken(refreshTokenValue: string) {
  return authRequest<LoginResult>('/auth/refresh', { refreshToken: refreshTokenValue });
}

export function getCurrentAccount() {
  return apiFetch<MineAccount>('/mine', { method: 'POST', body: '{}' });
}

export function logout() {
  return apiFetch<void>('/mine/logout', { method: 'POST', body: '{}' });
}
