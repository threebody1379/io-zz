import type { RouteRecordRaw } from 'vue-router';

/**
 * 电商中心：会员（主表 + 积分规则）、商品分类、商品、商品SKU、订单
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 *
 * 会员菜单约定（与后端资源树对应，会员域只暴露以下节点）：
 * - 会员积分规则：C 类型菜单，path=/ecs/member/account/point/rule → views/ecs/member/point-rule/index.vue
 * - 会员主表：父级菜单，path=/ecs/member → views/ecs/member/core/index.vue（列表页）
 * 会员数据（账户/积分/地址/发票）不再单独建菜单与路由，统一在会员详情抽屉内以 Tab 展示，
 * 由列表页「会员数据」下拉直接打开详情对应 Tab（避免子页面路由 404）。
 */
const ecsRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/ecs/member/point-rule/index.vue'),
    meta: {
      icon: 'lucide:award',
      title: '会员积分规则',
    },
    name: 'EcsMemberPointRule',
    path: '/ecs/member/account/point/rule',
  },
  {
    meta: {
      icon: 'lucide:users',
      title: '会员主表',
    },
    name: 'EcsMember',
    path: '/ecs/member',
    children: [
      {
        // 会员主表列表页：父菜单的默认落地页，不在菜单中重复展示；
        // 会员数据（账户/积分/地址/发票）在详情抽屉内以 Tab 展示，无独立子路由
        component: () => import('#/views/ecs/member/core/index.vue'),
        meta: {
          hideInMenu: true,
          title: '会员主表',
        },
        name: 'EcsMemberMain',
        path: '',
      },
    ],
  },
  {
    component: () => import('#/views/ecs/product-category/index.vue'),
    meta: {
      icon: 'lucide:folder-tree',
      title: '商品分类',
    },
    name: 'EcsProductCategory',
    path: '/ecs/product-category',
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
    component: () => import('#/views/ecs/product-sku/index.vue'),
    meta: {
      icon: 'lucide:boxes',
      title: '商品SKU',
    },
    name: 'EcsProductSku',
    path: '/ecs/product-sku',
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
