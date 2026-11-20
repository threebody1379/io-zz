// 菜单 / 权限模块（对接 iam-server /mine/**，随登录用户动态返回）
export * from './menu';

// iam 业务域模块（与 /system/iam/** 页面一一对应）
export * from './iam/account';
export * from './iam/account-session';
export * from './iam/agreement';
export * from './iam/app';
export * from './iam/resource';
export * from './iam/role';
export * from './iam/tenant';

// infra 基础设施域模块（与 /system/infra/** 页面一一对应）
export * from './infra';
