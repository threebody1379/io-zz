// 会员中心（Member）业务域（与 /member/** 页面一一对应，对接 member-server /api/member）
//
// 注意：本域类型/函数与 ecs/member 同名（由 ecs/member 移植而来），为避免顶层 barrel
// 出现重复导出，页面统一从 `#/api/member` 引入，本目录不并入 `#/api`。
// 关联用户信息 / 应用下拉沿用 iam 契约，权益规则门店下拉沿用 ecs 门店契约，公共类型沿用 common。
export * from '../common';
export * from '../ecs/store';
export * from '../system/iam/account';
export * from '../system/iam/app';

export * from './member';
export * from './member-account';
export * from './member-account-freeze';
export * from './member-account-trans';
export * from './member-address';
export * from './member-benefit';
export * from './member-category';
export * from './coupon';
export * from './coupon-template';
export * from './member-invoice-title';
export * from './member-point-rule';
