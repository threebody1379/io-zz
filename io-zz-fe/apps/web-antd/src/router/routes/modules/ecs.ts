import type { RouteRecordRaw } from 'vue-router';

/**
 * 电商中心：会员（主表 + 积分规则）、订单、商品中心（分类 / 品牌）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 *
 * 会员菜单约定（与后端资源树对应，会员域只暴露以下节点）：
 * - 会员积分规则：C 类型菜单，path=/ecs/member/account/point/rule → views/ecs/member/point-rule/index.vue
 * - 会员权益规则：C 类型菜单，path=/ecs/member/benefit-rule → views/ecs/member/benefit-rule/index.vue
 * - 会员主表：父级菜单，path=/ecs/member → views/ecs/member/core/index.vue（列表页）
 * 会员数据（账户/积分/权益/地址/发票）不再单独建菜单与路由，统一在会员详情抽屉内以 Tab 展示，
 * 由列表页「会员数据」下拉直接打开详情对应 Tab（避免子页面路由 404）。
 *
 * 商品中心（gc）菜单约定（对接 ecs-server /ecs/goods/**）：
 * - 商品分类：树形表格，path=/ecs/goods/category → views/ecs/goods/category/index.vue
 * - 品牌：简单列表，path=/ecs/goods/brand → views/ecs/goods/brand/index.vue
 * - 商品属性：简单列表，path=/ecs/goods/attr
 * - 商品SPU：简单列表，path=/ecs/goods/spu
 * - 商品SKU：简单列表（可由 SPU 列表「SKU」按钮带 spuId 跳转），path=/ecs/goods/sku → views/ecs/goods/attr/index.vue
 *
 * 售后中心（order/after-sale）菜单约定（对接 ecs-server /ecs/order/after-sale/**）：
 * - 售后订单：列表 + 详情 + 申请建单 + 按状态准入的审核 / 寄回 / 退款 / 换货发货 / 撤销售后动作，
 *   path=/ecs/order/after-sale → views/ecs/order/after-sale/index.vue
 *
 * 支付中心（pay）菜单约定（对接 ecs-server /ecs/pay/**）：
 * - 支付订单：简单列表 + Tab 详情（订单信息 / 关联退款单，退款行可再开退款详情），path=/ecs/pay/order → views/ecs/pay/order/index.vue
 * - 退款单：简单列表 + 详情（含原支付订单信息），path=/ecs/pay/refund → views/ecs/pay/refund/index.vue
 * - 支付渠道：简单列表 + 按渠道类型动态参数表单，path=/ecs/pay/channel → views/ecs/pay/channel/index.vue
 */
/**
 * 收银台支付页：下单成功后按 name 跳转的隐藏页面。
 * 生产环境 accessMode=backend，后端菜单不会下发该路由，需由 router/guard.ts 始终注册，
 * 与 Profile / agent 隐藏页的处理保持一致。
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
    component: () => import('#/views/ecs/member/benefit-rule/index.vue'),
    meta: {
      icon: 'lucide:gift',
      title: '会员权益规则',
    },
    name: 'EcsMemberBenefitRule',
    path: '/ecs/member/benefit-rule',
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
    component: () => import('#/views/ecs/goods/category/index.vue'),
    meta: {
      icon: 'lucide:folder-tree',
      title: '商品分类',
    },
    name: 'EcsGoodsCategory',
    path: '/ecs/goods/category',
  },
  {
    component: () => import('#/views/ecs/goods/brand/index.vue'),
    meta: {
      icon: 'lucide:tag',
      title: '品牌管理',
    },
    name: 'EcsGoodsBrand',
    path: '/ecs/goods/brand',
  },
  {
    component: () => import('#/views/ecs/goods/attr/index.vue'),
    meta: {
      icon: 'lucide:list-checks',
      title: '商品属性',
    },
    name: 'EcsGoodsAttr',
    path: '/ecs/goods/attr',
  },
  {
    component: () => import('#/views/ecs/goods/spu/index.vue'),
    meta: {
      icon: 'lucide:package',
      title: '商品SPU',
    },
    name: 'EcsGoodsSpu',
    path: '/ecs/goods/spu',
  },
  {
    component: () => import('#/views/ecs/goods/sku/index.vue'),
    meta: {
      icon: 'lucide:boxes',
      title: '商品SKU',
    },
    name: 'EcsGoodsSku',
    path: '/ecs/goods/sku',
  },
  {
    component: () => import('#/views/ecs/order/order/index.vue'),
    meta: {
      icon: 'lucide:shopping-cart',
      title: '订单管理',
    },
    name: 'EcsOrder',
    path: '/ecs/order',
  },
  {
    component: () => import('#/views/ecs/order/create/index.vue'),
    meta: {
      icon: 'lucide:plus-circle',
      title: '下单',
    },
    name: 'EcsOrderCreate',
    path: '/ecs/order/create',
  },
  ecsOrderPayRoute,
  {
    component: () => import('#/views/ecs/order/after-sale/index.vue'),
    meta: {
      icon: 'lucide:rotate-ccw',
      title: '售后订单',
    },
    name: 'EcsAfterSale',
    path: '/ecs/order/after-sale',
  },
  {
    component: () => import('#/views/ecs/merchant/merchant/index.vue'),
    meta: {
      icon: 'lucide:building-2',
      title: '商户管理',
    },
    name: 'EcsMerchant',
    path: '/ecs/merchant',
  },
  {
    component: () => import('#/views/ecs/merchant/store/index.vue'),
    meta: {
      icon: 'lucide:store',
      title: '门店管理',
    },
    name: 'EcsStore',
    path: '/ecs/merchant/store',
  },
  {
    component: () => import('#/views/ecs/pay/order/index.vue'),
    meta: {
      icon: 'lucide:receipt',
      title: '支付订单',
    },
    name: 'EcsPayOrder',
    path: '/ecs/pay/order',
  },
  {
    component: () => import('#/views/ecs/pay/refund/index.vue'),
    meta: {
      icon: 'lucide:undo-2',
      title: '退款单',
    },
    name: 'EcsPayRefund',
    path: '/ecs/pay/refund',
  },
  {
    component: () => import('#/views/ecs/pay/channel/index.vue'),
    meta: {
      icon: 'lucide:credit-card',
      title: '支付渠道',
    },
    name: 'EcsPayChannel',
    path: '/ecs/pay/channel',
  },
  {
    component: () => import('#/views/ecs/wms/warehouse/index.vue'),
    meta: {
      icon: 'lucide:warehouse',
      title: '仓库管理',
    },
    name: 'EcsWmsWarehouse',
    path: '/ecs/wms/warehouse',
  },
  {
    component: () => import('#/views/ecs/wms/inventory/index.vue'),
    meta: {
      icon: 'lucide:boxes',
      title: '商品库存',
    },
    name: 'EcsWmsInventory',
    path: '/ecs/wms/inventory',
  },
  {
    component: () => import('#/views/ecs/wms/stock-record/index.vue'),
    meta: {
      icon: 'lucide:arrow-left-right',
      title: '出入库流水',
    },
    name: 'EcsWmsStockRecord',
    path: '/ecs/wms/stock-record',
  },
  {
    component: () => import('#/views/ecs/tms/supplier/index.vue'),
    meta: {
      icon: 'lucide:truck',
      title: '承运商管理',
    },
    name: 'EcsTmsSupplier',
    path: '/ecs/tms/supplier',
  },
  {
    component: () => import('#/views/ecs/tms/express-order/index.vue'),
    meta: {
      icon: 'lucide:package-search',
      title: '物流单管理',
    },
    name: 'EcsTmsExpressOrder',
    path: '/ecs/tms/express-order',
  },
];

export default ecsRoutes;
