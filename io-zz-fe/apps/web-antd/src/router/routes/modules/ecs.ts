import type { RouteRecordRaw } from 'vue-router';

/**
 * 电商中心仅保留不在后端菜单树中的隐藏页（收银台支付页）。
 * 其余菜单与路由完全由后端 /iam/mine/resource 下发，不再维护静态副本。
 */
export const ecsOrderPayRoute: RouteRecordRaw = {
  component: () => import('#/views/ecs/order/pay/index.vue'),
  meta: {
    hideInMenu: true,
    icon: 'lucide:credit-card',
    title: '订单支付',
  },
  name: 'EcsOrderPay',
  path: '/ecs/order/pay',
};

const ecsRoutes: RouteRecordRaw[] = [];

export default ecsRoutes;
