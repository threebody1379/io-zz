import {
  appCopyrightPreferences,
  defineOverridesPreferences,
  definePreferencesExtension,
} from '@vben/preferences';

interface WebAntdPreferencesExtension {
  defaultTableSize: number;
  enableFormFullscreen: boolean;
  reportTitle: string;
  tenantMode: 'multi' | 'single';
}

/**
 * @description 项目配置文件
 * 只需要覆盖项目中的一部分配置，不需要的配置不用覆盖，会自动使用默认配置
 * !!! 更改配置后请清空缓存，否则可能不生效
 */
export const overridesPreferences = defineOverridesPreferences({
  // overrides
  app: {
    // backend 模式：菜单与路由完全由后端 /mine/resource 下发，
    // 不再内置固定的 dashboard（概览）等本地静态菜单，所有菜单均来自后端
    accessMode: 'backend',
    // 登录后的默认落地页：优先取后端返回的第一个菜单；
    // 该值仅作为后端未返回任何菜单时的兜底
    defaultHomePath: '/dashboard',
    // 关闭「复制偏好设置」：偏好设置抽屉底部不再显示该按钮（属开发调试用途）
    enableCopyPreferences: false,
    // iam-server 提供 /auth/refresh，启用 accessToken 过期自动刷新
    enableRefreshToken: true,
    // 默认页面布局：混合垂直（顶部一级菜单 + 侧边子菜单）
    layout: 'mixed-nav',
    name: import.meta.env.VITE_APP_TITLE,
  },
  copyright: appCopyrightPreferences,
  // 页脚当前仅承载版权信息，版权关闭后不再渲染空页脚（footer 内容为空会留白条）
  footer: {
    enable: false,
  },
  // 界面精简：仅中文单语言、无需时区切换
  // 语言切换（widget.languageToggle）与 时区按钮（widget.timezone）默认全局关闭
  widget: {
    languageToggle: false,
    timezone: false,
  },
});

export const preferencesExtension =
  definePreferencesExtension<WebAntdPreferencesExtension>({
    tabLabel: 'preferences.antd.tabLabel',
    title: 'preferences.antd.title',
    fields: [
      {
        component: 'switch',
        defaultValue: true,
        key: 'enableFormFullscreen',
        label: 'preferences.antd.fields.enableFormFullscreen.label',
        tip: 'preferences.antd.fields.enableFormFullscreen.tip',
      },
      {
        component: 'select',
        defaultValue: 'single',
        key: 'tenantMode',
        label: 'preferences.antd.fields.tenantMode.label',
        options: [
          {
            label: 'preferences.antd.fields.tenantMode.options.single.label',
            value: 'single',
          },
          {
            label: 'preferences.antd.fields.tenantMode.options.multi.label',
            value: 'multi',
          },
        ],
      },
      {
        component: 'number',
        componentProps: {
          max: 200,
          min: 10,
          step: 10,
        },
        defaultValue: 20,
        key: 'defaultTableSize',
        label: 'preferences.antd.fields.defaultTableSize.label',
      },
      {
        component: 'input',
        defaultValue: '',
        key: 'reportTitle',
        label: 'preferences.antd.fields.reportTitle.label',
        placeholder: 'preferences.antd.fields.reportTitle.placeholder',
      },
    ],
  });
