import type { ExpoConfig } from 'expo/config';

const projectId = process.env.EAS_PROJECT_ID ?? '00000000-0000-0000-0000-000000000000';
const updateUrl = process.env.EXPO_UPDATE_URL || `https://u.expo.dev/${projectId}`;

const config: ExpoConfig = {
  name: 'io-zz-app',
  slug: 'io-zz-app',
  version: '1.0.0',
  orientation: 'default',
  scheme: 'iozzapp',
  userInterfaceStyle: 'automatic',
  runtimeVersion: '1.0.0',
  updates: {
    enabled: true,
    checkAutomatically: 'ON_LOAD',
    url: updateUrl,
  },
  ios: {
    supportsTablet: true,
    bundleIdentifier: 'com.iozz.app',
  },
  android: {
    package: 'com.iozz.app',
    adaptiveIcon: {
      backgroundColor: '#E6F4FE',
      foregroundImage: './assets/images/android-icon-foreground.png',
      backgroundImage: './assets/images/android-icon-background.png',
      monochromeImage: './assets/images/android-icon-monochrome.png',
    },
    predictiveBackGestureEnabled: false,
  },
  web: {
    bundler: 'metro',
    output: 'server',
    favicon: './assets/images/favicon.png',
  },
  plugins: [
    'expo-router',
    ['expo-splash-screen', { image: './assets/images/splash-icon.png', resizeMode: 'contain', backgroundColor: '#ffffff' }],
    'expo-image-picker',
  ],
  experiments: {
    typedRoutes: true,
  },
  extra: {
    eas: { projectId },
  },
};

export default config;
