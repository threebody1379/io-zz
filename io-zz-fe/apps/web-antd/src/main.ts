import { initPreferences } from '@vben/preferences';
import { unmountGlobalLoading } from '@vben/utils';

import { overridesPreferences, preferencesExtension } from './preferences';

/**
 * 应用初始化完成之后再进行页面加载渲染
 */
async function initApplication() {
  // name用于指定项目唯一标识
  // 用于区分不同项目的偏好设置以及存储数据的key前缀以及其他一些需要隔离的数据
  const env = import.meta.env.PROD ? 'prod' : 'dev';
  const appVersion = import.meta.env.VITE_APP_VERSION;
  const namespace = `${import.meta.env.VITE_APP_NAMESPACE}-${appVersion}-${env}`;

  // 开发环境下，若 localStorage 中缓存的 accessMode 与代码覆盖值不一致，
  // 说明旧 preferences 缓存覆盖了新配置（preferences 加载逻辑是缓存优先），
  // 需要清理一次缓存，否则 accessMode/backend 等关键配置不会生效。
  if (import.meta.env.DEV) {
    try {
      const raw = localStorage.getItem(`${namespace}-preferences`);
      if (raw) {
        const cachedAccessMode = JSON.parse(raw)?.value?.app?.accessMode;
        const expectedAccessMode = overridesPreferences.app?.accessMode;
        if (
          expectedAccessMode &&
          cachedAccessMode &&
          cachedAccessMode !== expectedAccessMode
        ) {
          localStorage.removeItem(`${namespace}-preferences`);
          console.warn(
            `[initApplication] 清除过时的 preferences 缓存（accessMode: ${cachedAccessMode} → ${expectedAccessMode}）`,
          );
        }
      }
    } catch {
      // ignore
    }
  }

  // app偏好设置初始化
  await initPreferences({
    extension: preferencesExtension,
    namespace,
    overrides: overridesPreferences,
  });

  // 强制覆盖缓存中的 widget 开关：语言切换与时区按钮始终关闭
  //（preferences 初始化逻辑是缓存优先，旧缓存可能覆盖配置文件的 false）
  // 同时强制关闭版权：页脚不展示版权、偏好设置「布局」不展示版权设置项
  const { updatePreferences } = await import('@vben/preferences');
  updatePreferences({
    app: {
      // 偏好设置抽屉底部不显示「复制偏好设置」按钮
      enableCopyPreferences: false,
    },
    copyright: {
      enable: false,
      settingShow: false,
    },
    widget: {
      languageToggle: false,
      timezone: false,
    },
  });

  // 启动应用并挂载
  // vue应用主要逻辑及视图
  const { bootstrap } = await import('./bootstrap');
  await bootstrap(namespace);

  // 移除并销毁loading
  unmountGlobalLoading();
}

initApplication();
