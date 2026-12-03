import * as Device from 'expo-device';

import { secureStorage } from '@/src/services/native/secure-storage';

function hash32(input: string): string {
  let hash = 0x811c9dc5;
  for (let i = 0; i < input.length; i += 1) {
    hash ^= input.charCodeAt(i);
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  return hash.toString(16).padStart(8, '0');
}

let cachedFingerprint: null | Promise<string> = null;

export function getDeviceFingerprint(): Promise<string> {
  if (cachedFingerprint) {
    return cachedFingerprint;
  }

  cachedFingerprint = (async () => {
    const stored = await secureStorage.getFingerprint();
    if (stored) {
      return stored;
    }

    const signal = [
      Device.osInternalBuildId ?? '',
      Device.modelId ?? '',
      Device.modelName ?? '',
      Device.brand ?? '',
      Device.osName ?? '',
      Device.osVersion ?? '',
      String(Device.deviceType ?? ''),
    ].join('|');

    const fingerprint = `${hash32(`io-zz-app:${signal}`)}${hash32(`io-zz-salt:${signal}`)}`;
    await secureStorage.setFingerprint(fingerprint);
    return fingerprint;
  })();

  return cachedFingerprint;
}
