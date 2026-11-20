import type { AuthApi } from '#/api';
import type { Recordable, UserInfo } from '@vben/types';

import { ref } from 'vue';
import { useRouter } from 'vue-router';

import { LOGIN_PATH } from '@vben/constants';
import { preferences } from '@vben/preferences';
import { resetAllStores, useAccessStore, useUserStore } from '@vben/stores';

import { notification } from 'ant-design-vue';
import { defineStore } from 'pinia';

import {
  emailLoginApi,
  getUserInfoApi,
  loginApi,
  logoutApi,
  phoneLoginApi,
} from '#/api';
import { $t } from '#/locales';
import { generateAccess, getFirstMenuPath } from '#/router/access';
import { accessRoutes } from '#/router/routes';

export const useAuthStore = defineStore('auth', () => {
  const accessStore = useAccessStore();
  const userStore = useUserStore();
  const router = useRouter();

  const loginLoading = ref(false);

  /**
   * 初始化动态路由与菜单（基于后端 /mine/resource）
   * @description 登录成功后提前执行，避免守卫首次导航时再次请求菜单；
   * 同时会把首页地址（第一个可访问页面）回填到 userInfo。
   */
  async function initDynamicAccess(roles: string[]) {
    const { accessibleMenus, accessibleRoutes } = await generateAccess({
      roles,
      router,
      routes: accessRoutes,
    });
    accessStore.setAccessMenus(accessibleMenus);
    accessStore.setAccessRoutes(accessibleRoutes);
    accessStore.setIsAccessChecked(true);
  }

  /**
   * 登录后的默认跳转地址
   * @description 优先取后端返回的第一个菜单路径（accessMode=backend，
   * 菜单完全由后端下发，不再固定跳转本地 dashboard）；后端无菜单时兜底使用
   * preferences.app.defaultHomePath。
   */
  function getHomePath() {
    const firstMenu = getFirstMenuPath(accessStore.accessMenus);
    return firstMenu || preferences.app.defaultHomePath;
  }

  /**
   * 登录通用处理：取令牌 → 拉取用户信息 → 初始化动态路由 → 跳转
   * @param doLogin 具体登录请求（账号密码 / 邮箱验证码）
   * @param onSuccess 登录成功回调（不传则跳首页）
   */
  async function handleLogin(
    doLogin: () => Promise<AuthApi.LoginResult>,
    onSuccess?: () => Promise<void> | void,
  ) {
    // 异步处理用户登录操作并获取 accessToken
    let userInfo: null | UserInfo = null;
    try {
      loginLoading.value = true;
      const loginResult = await doLogin();
      const { accessToken, refreshToken } = loginResult;

      // 如果成功获取到 accessToken
      if (accessToken) {
        accessStore.setAccessToken(accessToken);
        // 保存 refreshToken，用于 accessToken 过期后自动刷新
        if (refreshToken) {
          accessStore.setRefreshToken(refreshToken);
        }

        // 获取用户信息并存储到 accessStore 中
        userInfo = await fetchUserInfo();

        // /mine 未返回头像时，回退使用登录接口返回的头像
        if (!userInfo?.avatar && loginResult.avatar) {
          userInfo.avatar = loginResult.avatar;
          userStore.setUserInfo(userInfo);
        }

        // 初始化动态路由与菜单（iam-server 无独立权限码接口，菜单已同步权限码）
        await initDynamicAccess(userInfo.roles ?? []);

        if (accessStore.loginExpired) {
          accessStore.setLoginExpired(false);
        } else {
          onSuccess ? await onSuccess?.() : await router.push(getHomePath());
        }

        if (userInfo?.realName) {
          notification.success({
            description: `${$t('authentication.loginSuccessDesc')}:${userInfo?.realName}`,
            duration: 3,
            message: $t('authentication.loginSuccess'),
          });
        }
      }
    } finally {
      loginLoading.value = false;
    }

    return {
      userInfo,
    };
  }

  /**
   * 账号密码登录
   * @param params 登录表单数据（username / password）
   */
  function authLogin(
    params: Recordable<any>,
    onSuccess?: () => Promise<void> | void,
  ) {
    return handleLogin(() => loginApi(params), onSuccess);
  }

  /**
   * 邮箱验证码登录
   * @param params 邮箱与验证码（email / code）
   */
  function authEmailLogin(
    params: AuthApi.EmailLoginParams,
    onSuccess?: () => Promise<void> | void,
  ) {
    return handleLogin(() => emailLoginApi(params), onSuccess);
  }

  /**
   * 手机号验证码登录
   * @param params 手机号与短信验证码（phone / code）
   */
  function authPhoneLogin(
    params: AuthApi.PhoneLoginParams,
    onSuccess?: () => Promise<void> | void,
  ) {
    return handleLogin(() => phoneLoginApi(params), onSuccess);
  }

  async function logout(redirect: boolean = true) {
    try {
      await logoutApi();
    } catch {
      // 不做任何处理
    }
    resetAllStores();
    accessStore.setLoginExpired(false);

    // 回登录页带上当前路由地址
    await router.replace({
      path: LOGIN_PATH,
      query: redirect
        ? {
            redirect: encodeURIComponent(router.currentRoute.value.fullPath),
          }
        : {},
    });
  }

  async function fetchUserInfo() {
    const userInfo = await getUserInfoApi();
    userStore.setUserInfo(userInfo);
    return userInfo;
  }

  function $reset() {
    loginLoading.value = false;
  }

  return {
    $reset,
    authEmailLogin,
    authLogin,
    authPhoneLogin,
    fetchUserInfo,
    initDynamicAccess,
    loginLoading,
    logout,
  };
});
