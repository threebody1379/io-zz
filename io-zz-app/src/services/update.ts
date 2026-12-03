import * as Updates from 'expo-updates';

export type UpdateStatus =
  | 'idle'
  | 'checking'
  | 'downloading'
  | 'available'
  | 'up-to-date'
  | 'restarting'
  | 'error';

export interface UpdateState {
  status: UpdateStatus;
  mandatory: boolean;
  channel: string;
  message?: string;
}

function state(status: UpdateStatus, message?: string, mandatory = false): UpdateState {
  return { status, mandatory, channel: Updates.channel ?? 'unknown', message };
}

export async function checkForUpdate(): Promise<UpdateState> {
  if (__DEV__) {
    return state('idle', '开发环境跳过热更新检查');
  }

  try {
    const result = await Updates.checkForUpdateAsync();
    if (!result.isAvailable) {
      return state('up-to-date', '已是最新版本');
    }

    const metadata =
      'metadata' in result.manifest
        ? (result.manifest as { metadata?: Record<string, unknown> }).metadata
        : undefined;
    const mandatory = metadata?.mandatory === true;
    return state('available', '发现新版本，正在下载', mandatory);
  } catch (error) {
    return state('error', error instanceof Error ? error.message : '检查更新失败');
  }
}

export async function fetchUpdate(mandatory = false): Promise<UpdateState> {
  try {
    const result = await Updates.fetchUpdateAsync();
    if (!result.isNew && !result.isRollBackToEmbedded) {
      return state('up-to-date', '已是最新版本');
    }
    return state('available', '新版本已就绪，重启后生效', mandatory);
  } catch (error) {
    return state('error', error instanceof Error ? error.message : '下载更新失败');
  }
}
