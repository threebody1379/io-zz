export const env = {
  apiBaseUrl: process.env.EXPO_PUBLIC_API_BASE_URL ?? 'http://localhost:8092',
  apiPrefix: process.env.EXPO_PUBLIC_API_PREFIX ?? '/iam',
  appCode: process.env.EXPO_PUBLIC_APP_CODE ?? 'ops-console',
  clientVersion: process.env.EXPO_PUBLIC_CLIENT_VERSION ?? '1.0.0',
} as const;
