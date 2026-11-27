import type {
  ComponentRecordType,
  GenerateMenuAndRoutesOptions,
  MenuRecordRaw,
  RouteRecordStringComponent,
} from '@vben/types';

import { generateAccessible } from '@vben/access';
import { preferences } from '@vben/preferences';

import { message } from 'ant-design-vue';

import { getAllMenusApi } from '#/api';
import { BasicLayout, IFrameView } from '#/layouts';
import { $t } from '#/locales';
import { mergeMemberMenus } from '#/router/member-menus';
import { mergeSnsMenus } from '#/router/sns-menus';
import { mergeWmsMenus } from '#/router/wms-menus';

const forbiddenComponent = () => import('#/views/_core/fallback/forbidden.vue');

/** 剔除后端菜单库中残留的 ECS 商户 / 门店菜单，避免加载已删除的页面 */
function removeLegacyMerchantMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  return menus.flatMap((menu) => {
    const children = menu.children
      ? removeLegacyMerchantMenus(menu.children)
      : menu.children;
    if (menu.path?.startsWith('/ecs/merchant') || menu.path === '/ecs/store') {
      return [];
    }
    return [{ ...menu, children }];
  });
}

async function generateAccess(options: GenerateMenuAndRoutesOptions) {
  const pageMap: ComponentRecordType = import.meta.glob('../views/**/*.vue');

  const layoutMap: ComponentRecordType = {
    BasicLayout,
    IFrameView,
  };

  return await generateAccessible(preferences.app.accessMode, {
    ...options,
    fetchMenuListAsync: async () => {
      message.loading({
        content: `${$t('common.loadingMenu')}...`,
        duration: 1.5,
      });
      return removeLegacyMerchantMenus(
        mergeSnsMenus(
          mergeMemberMenus(mergeWmsMenus(await getAllMenusApi())),
        ),
      );
    },
    // 可以指定没有权限跳转403页面
    forbiddenComponent,
    // 如果 route.meta.menuVisibleWithForbidden = true
    layoutMap,
    pageMap,
  });
}

export { generateAccess };

/**
 * 查找菜单树中第一个可访问的菜单路径（用于登录落地页 / 根路由重定向）
 * @description 外链菜单（path 为 http(s) 地址）无本地页面，不应作为落地页
 */
export function getFirstMenuPath(menus: MenuRecordRaw[]): string {
  for (const menu of menus) {
    if (menu.children?.length) {
      const childPath = getFirstMenuPath(menu.children);
      if (childPath) {
        return childPath;
      }
    } else if (menu.path && !/^https?:\/\//.test(menu.path)) {
      return menu.path;
    }
  }
  return '';
}
