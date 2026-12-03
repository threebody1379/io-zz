import { env } from '@/src/config/env';
import { secureStorage } from '@/src/services/native/secure-storage';

export const SUCCESS_CODE = '0000200';
export const AUTH_FAIL_CODE = '0004001';

interface ApiEnvelope<T> {
  code?: string;
  data?: T;
  msg?: string;
}

export class ApiError extends Error {
  constructor(
    message: string,
    readonly code?: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

export async function apiFetch<T>(
  path: string,
  init?: RequestInit,
  options?: { skipAuth?: boolean },
): Promise<T> {
  const token = options?.skipAuth ? null : await secureStorage.getAccessToken();
  const response = await fetch(`${env.apiBaseUrl}${env.apiPrefix}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...init?.headers,
    },
  });

  const text = await response.text();
  if (!text) {
    if (!response.ok) {
      throw new ApiError(`HTTP ${response.status}`, String(response.status));
    }
    return undefined as T;
  }

  const payload = JSON.parse(text) as ApiEnvelope<T>;
  if (payload.code && payload.code !== SUCCESS_CODE) {
    throw new ApiError(payload.msg ?? `业务错误 ${payload.code}`, payload.code);
  }
  if (!response.ok) {
    throw new ApiError(payload.msg ?? `HTTP ${response.status}`, String(response.status));
  }

  return (payload.data ?? payload) as T;
}
