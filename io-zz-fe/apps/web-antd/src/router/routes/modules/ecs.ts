import type { RouteRecordRaw } from 'vue-router';

/**
 * 电商中心：会员（主表 + 账户/积分/地址/发票 + 积分规则）、商品分类、商品、订单
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 *
 * 会员菜单约定（与后端资源树对应，会员域只暴露以下节点）：
 * - 会员积分规则：C 类型菜单，path=/ecs/member/account/point/rule → views/ecs/member/point-rule/index.vue
 * - 会员主表：父级菜单，path=/ecs/member → views/ecs/member/core/index.vue（列表页），下挂：
 *   - 账户：/ecs/member/account → views/ecs/member/account/index.vue
 *   - 积分：/ecs/member/points  → views/ecs/member/points/index.vue
 *   - 地址：/ecs/member/address → views/ecs/member/address/index.vue
 *   - 发票：/ecs/member/invoice → views/ecs/member/invoice/index.vue
 * 账户流水（member_account_trans）不单独建菜单，由「积分」页只读展示。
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
        // 会员主表列表页：父菜单的默认落地页，不在菜单中重复展示
        component: () => import('#/views/ecs/member/core/index.vue'),
        meta: {
          hideInMenu: true,
          title: '会员主表',
        },
        name: 'EcsMemberMain',
        path: '',
      },
      {
        component: () => import('#/views/ecs/member/account/index.vue'),
        meta: {
          icon: 'lucide:wallet',
          title: '账户',
        },
        name: 'EcsMemberAccount',
        path: 'account',
      },
      {
        component: () => import('#/views/ecs/member/points/index.vue'),
        meta: {
          icon: 'lucide:coins',
          title: '积分',
        },
        name: 'EcsMemberPoints',
        path: 'points',
      },
      {
        component: () => import('#/views/ecs/member/address/index.vue'),
        meta: {
          icon: 'lucide:map-pin',
          title: '地址',
        },
        name: 'EcsMemberAddress',
        path: 'address',
      },
      {
        component: () => import('#/views/ecs/member/invoice/index.vue'),
        meta: {
          icon: 'lucide:file-text',
          title: '发票',
        },
        name: 'EcsMemberInvoice',
        path: 'invoice',
      },
    ],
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
