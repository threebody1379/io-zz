// 菜单 / 权限模块（对接 uc-server /mine/**，随登录用户动态返回）
export * from './menu';

// uc 业务域模块（与 /system/uc/** 页面一一对应）
export * from './uc/account';
export * from './uc/account-session';
export * from './uc/agreement';
export * from './uc/app';
export * from './uc/resource';
export * from './uc/role';
export * from './uc/tenant';

// infra 基础设施域模块（与 /system/infra/** 页面一一对应）
export * from './infra';
