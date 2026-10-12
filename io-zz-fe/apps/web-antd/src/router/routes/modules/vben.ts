import type { RouteRecordRaw } from 'vue-router';

import { $t } from '#/locales';

/**
 * 个人中心（Profile）：头像下拉「个人中心」跳转目标（hideInMenu，不进左侧菜单）。
 * 生产环境菜单由后端 /mine/resource 动态生成，Profile 不在后端 resource 中，
 * accessMode=backend 时 generateAccess 不会下发该路由，需始终注册（见 router/guard.ts）
 * 以保证可访问，与 agent 绑定页处理保持一致。
 */
export const profileRoutes: RouteRecordRaw[] = [
  {
    name: 'Profile',
    path: '/profile',
    component: () => import('#/views/_core/profile/index.vue'),
    meta: {
      icon: 'lucide:user',
      hideInMenu: true,
      title: $t('page.auth.profile'),
    },
  },
];

const routes: RouteRecordRaw[] = [...profileRoutes];

export default routes;
