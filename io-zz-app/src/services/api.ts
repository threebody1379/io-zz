import { env } from '@/src/config/env';
import { tokenStorage } from '@/src/services/native/secure-storage';

interface ApiEnvelope<T> {
  code?: number;
  data?: T;
  message?: string;
}

export async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const token = await tokenStorage.get();
  const response = await fetch(`${env.apiBaseUrl}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...init?.headers,
    },
  });

  const payload = (await response.json()) as ApiEnvelope<T>;
  if (!response.ok) {
    throw new Error(payload.message ?? `HTTP ${response.status}`);
  }
  if (payload.code !== undefined && payload.code !== 0 && payload.code !== 200) {
    throw new Error(payload.message ?? `业务错误 ${payload.code}`);
  }

  return (payload.data ?? payload) as T;
}
