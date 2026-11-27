import type { RouteRecordStringComponent } from '@vben/types';

/**
 * SNS 业务域菜单（对接 sns-server）
 * @description accessMode=backend 时菜单由 /iam/mine/resource 下发；
 * 当前尚无页面，静态菜单树为空，后续落地页面时在此登记并以 {path}/index 约定解析组件。
 * 后端一旦下发 path=/sns 的菜单，本文件不再追加，保证菜单权限仍由后端控制。
 */
const snsMenus: RouteRecordStringComponent[] = [];

export function mergeSnsMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  if (menus.some((item) => item.path === '/sns')) {
    return menus;
  }
  return [...menus, ...snsMenus];
}
