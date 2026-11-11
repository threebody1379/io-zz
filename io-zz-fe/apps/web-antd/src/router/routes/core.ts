import type { RouteRecordRaw } from 'vue-router';

import { LOGIN_PATH } from '@vben/constants';
import { preferences } from '@vben/preferences';
import { useAccessStore } from '@vben/stores';

import { $t } from '#/locales';

import { getFirstMenuPath } from '../access';

const BasicLayout = () => import('#/layouts/basic.vue');
const AuthPageLayout = () => import('#/layouts/auth.vue');
/** 全局404页面 */
const fallbackNotFoundRoute: RouteRecordRaw = {
  component: () => import('#/views/_core/fallback/not-found.vue'),
  meta: {
    hideInBreadcrumb: true,
    hideInMenu: true,
    hideInTab: true,
    title: '404',
  },
  name: 'FallbackNotFound',
  path: '/:path(.*)*',
};

/** 基本路由，这些路由是必须存在的 */
const coreRoutes: RouteRecordRaw[] = [
  /**
   * 根路由
   * 使用基础布局，作为所有页面的父级容器，子级就不必配置BasicLayout。
   * 此路由必须存在，且不应修改
   */
  {
    component: BasicLayout,
    meta: {
      hideInBreadcrumb: true,
      title: 'Root',
    },
    name: 'Root',
    path: '/',
    // 根路由重定向：优先跳转后端返回的第一个菜单（accessMode=backend，
    // 不再固定跳 dashboard）；后端无菜单时兜底使用配置值
    redirect: () => {
      const menus = useAccessStore().accessMenus;
      return getFirstMenuPath(menus) || preferences.app.defaultHomePath;
    },
    children: [],
  },
  {
    component: AuthPageLayout,
    meta: {
      hideInTab: true,
      title: 'Authentication',
    },
    name: 'Authentication',
    path: '/auth',
    redirect: LOGIN_PATH,
    children: [
      {
        name: 'Login',
        path: 'login',
        component: () => import('#/views/_core/authentication/login.vue'),
        meta: {
          title: $t('page.auth.login'),
        },
      },
      {
        name: 'CodeLogin',
        path: 'code-login',
        component: () => import('#/views/_core/authentication/code-login.vue'),
        meta: {
          title: $t('page.auth.codeLogin'),
        },
      },
      {
        name: 'QrCodeLogin',
        path: 'qrcode-login',
        component: () =>
          import('#/views/_core/authentication/qrcode-login.vue'),
        meta: {
          title: $t('page.auth.qrcodeLogin'),
        },
      },
      {
        name: 'ForgetPassword',
        path: 'forget-password',
        component: () =>
          import('#/views/_core/authentication/forget-password.vue'),
        meta: {
          title: $t('page.auth.forgetPassword'),
        },
      },
      {
        name: 'Register',
        path: 'register',
        component: () => import('#/views/_core/authentication/register.vue'),
        meta: {
          title: $t('page.auth.register'),
        },
      },
      {
        name: 'PrivacyPolicy',
        path: 'privacy-policy',
        component: () => import('#/views/_core/privacy-policy/index.vue'),
        meta: {
          hideInMenu: true,
          title: '隐私政策与服务条款',
        },
      },
    ],
  },
  /**
   * 报表对外分享公开页（免登录）：通过短链 / 长链访问，按分享令牌渲染报表。
   * 独立顶层路由、不套用基础布局（避免菜单/登录态干扰）；coreRoutes 不经过权限拦截，
   * 同时声明 ignoreAccess，未登录用户也能直接访问。
   */
  {
    name: 'ReportShare',
    path: '/share/report/:token',
    component: () => import('#/views/report/share/index.vue'),
    meta: {
      hideInBreadcrumb: true,
      hideInMenu: true,
      hideInTab: true,
      ignoreAccess: true,
      title: '报表分享',
    },
  },
];

export { coreRoutes, fallbackNotFoundRoute };
