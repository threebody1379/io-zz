import type { Router } from 'vue-router';

import { LOGIN_PATH } from '@vben/constants';
import { preferences } from '@vben/preferences';
import { useAccessStore, useUserStore } from '@vben/stores';
import { startProgress, stopProgress } from '@vben/utils';

import { accessRoutes, coreRouteNames } from '#/router/routes';
import agentDslBindingRoutes from '#/router/routes/modules/agent/binding';
import agentRagRoutes from '#/router/routes/modules/agent/rag';
import { ecsOrderPayRoute } from '#/router/routes/modules/ecs';
import { profileRoutes } from '#/router/routes/modules/vben';
import { useAuthStore } from '#/store';

import { generateAccess, getFirstMenuPath } from './access';

/**
 * 通用守卫配置
 * @param router
 */
function setupCommonGuard(router: Router) {
  // 记录已经加载的页面
  const loadedPaths = new Set<string>();

  router.beforeEach((to) => {
    to.meta.loaded = loadedPaths.has(to.path);

    // 页面加载进度条
    if (!to.meta.loaded && preferences.transition.progress) {
      startProgress();
    }
    return true;
  });

  router.afterEach((to) => {
    // 记录页面是否加载,如果已经加载，后续的页面切换动画等效果不在重复执行

    loadedPaths.add(to.path);

    // 关闭页面加载进度条
    if (preferences.transition.progress) {
      stopProgress();
    }
  });
}

/**
 * 权限访问守卫配置
 * @param router
 */
function setupAccessGuard(router: Router) {
  router.beforeEach(async (to, from) => {
    const accessStore = useAccessStore();
    const userStore = useUserStore();
    const authStore = useAuthStore();

    // 登录落地页：优先取后端返回的第一个菜单路径，兜底使用配置值
    const homePath =
      getFirstMenuPath(accessStore.accessMenus) ||
      preferences.app.defaultHomePath;

    // 基本路由，这些路由不需要进入权限拦截
    if (coreRouteNames.includes(to.name as string)) {
      if (to.path === LOGIN_PATH && accessStore.accessToken) {
        return decodeURIComponent(
          (to.query?.redirect as string) ||
            userStore.userInfo?.homePath ||
            homePath,
        );
      }
      return true;
    }

    // accessToken 检查
    if (!accessStore.accessToken) {
      // 明确声明忽略权限访问权限，则可以访问
      if (to.meta.ignoreAccess) {
        return true;
      }

      // 没有访问权限，跳转登录页面
      if (to.fullPath !== LOGIN_PATH) {
        return {
          path: LOGIN_PATH,
          // 如不需要，直接删除 query
          query:
            to.fullPath === homePath
              ? {}
              : { redirect: encodeURIComponent(to.fullPath) },
          // 携带当前跳转的页面，登录后重新跳转该页面
          replace: true,
        };
      }
      return to;
    }

    // 是否已经生成过动态路由
    if (accessStore.isAccessChecked) {
      return true;
    }

    // 生成路由表
    // 当前登录用户拥有的角色标识列表
    const userInfo = userStore.userInfo || (await authStore.fetchUserInfo());
    const userRoles = userInfo.roles ?? [];

    // 生成菜单和路由
    const { accessibleMenus, accessibleRoutes } = await generateAccess({
      roles: userRoles,
      router,
      // 则会在菜单中显示，但是访问会被重定向到403
      routes: accessRoutes,
    });

    // 保存菜单信息和路由信息
    accessStore.setAccessMenus(accessibleMenus);
    accessStore.setAccessRoutes(accessibleRoutes);
    accessStore.setIsAccessChecked(true);

    // 绑定 Skill/Tool 为本地独立页面（按 name 跳转，hideInMenu），
    // 后端菜单（accessMode=backend）不会下发该路由，需始终注册以保证可访问。
    // 注册到 Root 下以复用基础布局。
    agentDslBindingRoutes.forEach((route) => {
      if (route.name && !router.hasRoute(route.name)) {
        router.addRoute('Root', route);
      }
    });
    // 个人中心 Profile：同 agent 绑定页，后端菜单不会下发，需始终注册以保证可访问
    profileRoutes.forEach((route) => {
      if (route.name && !router.hasRoute(route.name)) {
        router.addRoute('Root', route);
      }
    });
    // 知识域（rag）中 hideInMenu 且无后端菜单下发的独立页面（如知识库召回测试），
    // 后端菜单（accessMode=backend）不会下发该路由，需始终注册以保证可访问（按 name 跳转）
    agentRagRoutes.forEach((route) => {
      if (route.name && !router.hasRoute(route.name)) {
        router.addRoute('Root', route);
      }
    });
    // 收银台支付页：下单成功后按 name 跳转，后端菜单不下发该隐藏页，需始终注册；
    // frontend 模式下静态路由已注册，hasRoute 会跳过，避免重复添加。
    if (!router.hasRoute('EcsOrderPay')) {
      router.addRoute('Root', ecsOrderPayRoute);
    }
    const redirectPath = (from.query.redirect ??
      (to.path === homePath
        ? userInfo.homePath || homePath
        : to.fullPath)) as string;

    return {
      ...router.resolve(decodeURIComponent(redirectPath)),
      replace: true,
    };
  });
}

/**
 * 项目守卫配置
 * @param router
 */
function createRouterGuard(router: Router) {
  /** 通用 */
  setupCommonGuard(router);
  /** 权限访问 */
  setupAccessGuard(router);
}

export { createRouterGuard };
