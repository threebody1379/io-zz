import type { RouteRecordRaw } from 'vue-router';

/**
 * 电商中心：会员、商品分类、商品、订单
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 */
const ecsRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/ecs/member/index.vue'),
    meta: {
      icon: 'lucide:users',
      title: '会员管理',
    },
    name: 'EcsMember',
    path: '/ecs/member',
  },
  {
    component: () => import('#/views/ecs/category/index.vue'),
    meta: {
      icon: 'lucide:folder-tree',
      title: '商品分类',
    },
    name: 'EcsCategory',
    path: '/ecs/category',
  },
  {
    component: () => import('#/views/ecs/product/index.vue'),
    meta: {
      icon: 'lucide:package',
      title: '商品管理',
    },
    name: 'EcsProduct',
    path: '/ecs/product',
  },
  {
    component: () => import('#/views/ecs/order/index.vue'),
    meta: {
      icon: 'lucide:shopping-cart',
      title: '订单管理',
    },
    name: 'EcsOrder',
    path: '/ecs/order',
  },
];

export default ecsRoutes;
