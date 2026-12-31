import { env } from '@/src/config/env';
import { apiFetch } from '@/src/services/api';

export interface Agreement {
  id: number;
  name: string;
  content?: string;
  code?: string;
}

export function getPublishedAgreements(scene: 'LOGIN' | 'REGISTER') {
  return apiFetch<Agreement[]>(
    '/agreement/published',
    {
      method: 'POST',
      body: JSON.stringify({ appCode: env.appCode, scene }),
    },
    { skipAuth: true },
  );
}
