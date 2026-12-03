import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';

const ACCESS_TOKEN_KEY = 'iozz_access_token';
const REFRESH_TOKEN_KEY = 'iozz_refresh_token';
const FINGERPRINT_KEY = 'iozz_device_fingerprint';

const memoryStore = new Map<string, string>();
const useMemory = Platform.OS === 'web';

async function getItem(key: string) {
  return useMemory ? (memoryStore.get(key) ?? null) : SecureStore.getItemAsync(key);
}

async function setItem(key: string, value: string) {
  if (useMemory) {
    memoryStore.set(key, value);
    return;
  }
  await SecureStore.setItemAsync(key, value);
}

async function removeItem(key: string) {
  if (useMemory) {
    memoryStore.delete(key);
    return;
  }
  await SecureStore.deleteItemAsync(key);
}

export const secureStorage = {
  getAccessToken: () => getItem(ACCESS_TOKEN_KEY),
  setAccessToken: (token: string) => setItem(ACCESS_TOKEN_KEY, token),
  removeAccessToken: () => removeItem(ACCESS_TOKEN_KEY),
  getRefreshToken: () => getItem(REFRESH_TOKEN_KEY),
  setRefreshToken: (token: string) => setItem(REFRESH_TOKEN_KEY, token),
  removeRefreshToken: () => removeItem(REFRESH_TOKEN_KEY),
  getFingerprint: () => getItem(FINGERPRINT_KEY),
  setFingerprint: (fingerprint: string) => setItem(FINGERPRINT_KEY, fingerprint),
};

export const tokenStorage = {
  get: secureStorage.getAccessToken,
  set: secureStorage.setAccessToken,
  remove: secureStorage.removeAccessToken,
};
