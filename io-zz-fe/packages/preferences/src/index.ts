import type {
  CustomPreferencesRecord,
  Preferences,
  PreferencesExtension,
} from '@vben-core/preferences';
import type { DeepPartial } from '@vben-core/typings';

/**
 * 如果你想所有的app都使用相同的默认偏好设置，你可以在这里定义
 * 而不是去修改 @vben-core/preferences 中的默认偏好设置
 * @param preferences
 * @returns
 */

function defineOverridesPreferences(preferences: DeepPartial<Preferences>) {
  return preferences;
}

function definePreferencesExtension<
  TCustomPreferences extends object = CustomPreferencesRecord,
>(extension: PreferencesExtension<TCustomPreferences>) {
  return extension;
}

/**
 * 应用级版权配置，供各 app 的 preferences 覆盖使用
 * @description 自有产品不展示 Vben 版权与示例备案号：
 *   enable=false —— 页脚不渲染版权信息；
 *   settingShow=false —— 偏好设置「布局」中不展示版权设置分组；
 *   其余字段保留，后续需要开启版权时改回 enable/settingShow 即可
 */
const appCopyrightPreferences = {
  companyName: '',
  companySiteLink: '',
  date: '2024',
  enable: false,
  icp: '',
  icpLink: '',
  settingShow: false,
} satisfies DeepPartial<Preferences>['copyright'];

export {
  appCopyrightPreferences,
  defineOverridesPreferences,
  definePreferencesExtension,
};

export * from '@vben-core/preferences';
