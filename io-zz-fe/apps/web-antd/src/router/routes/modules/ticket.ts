import type { RouteRecordRaw } from 'vue-router';

/**
 * 工单系统：工单主档（建单 / 流转 / 统计）
 * @description 生产环境菜单由后端 /mine/resource 动态生成（accessMode=backend 时本文件不生效），
 * 本文件仅作为无后端时的本地开发访问入口保留。
 *
 * 后端资源树（uc_resource 种子）约定，path 即视图目录（C 菜单 component 由 path 派生为 {path}/index）：
 * - 工单中心：M 目录，path=/ticket（纯目录，非页面；前端自动重定向到第一个子菜单）
 * - 工单列表：C 菜单，path=/ticket/ticket → views/ticket/ticket/index.vue
 * - 工单分类：C 菜单，path=/ticket/category → views/ticket/category/index.vue（树形维护页）
 * - 工单类型：C 菜单，path=/ticket/type → views/ticket/type/index.vue
 * - SLA 配置：C 菜单，path=/ticket/sla-config → views/ticket/sla-config/index.vue
 * - 工作组维护复用 flow 的 /flow/template/group，ticket 域不再单独提供组管理入口
 *
 * 注意：本静态表把 /ticket 直接挂在列表页、且无 /ticket/ticket 段，与后端资源树 path 不同，
 * 两套路由互不影响（backend 模式忽略本表）；修改菜单以 uc-data.sql 的 uc_resource 为准。
 */
const ticketRoutes: RouteRecordRaw[] = [
  {
    meta: {
      icon: 'lucide:ticket',
      title: '工单管理',
    },
    name: 'Ticket',
    path: '/ticket',
    children: [
      {
        // 工单列表页：父菜单的默认落地页，不在菜单中重复展示
        component: () => import('#/views/ticket/ticket/index.vue'),
        meta: {
          hideInMenu: true,
          title: '工单列表',
        },
        name: 'TicketList',
        path: '',
      },
    ],
  },
  {
    meta: {
      icon: 'lucide:folder-tree',
      title: '工单分类',
    },
    name: 'TicketCategory',
    path: '/ticket/category',
    children: [
      {
        component: () => import('#/views/ticket/category/index.vue'),
        meta: {
          hideInMenu: true,
          title: '工单分类列表',
        },
        name: 'TicketCategoryList',
        path: '',
      },
    ],
  },
  {
    meta: {
      icon: 'lucide:list-tree',
      title: '工单类型',
    },
    name: 'TicketType',
    path: '/ticket/type',
    children: [
      {
        component: () => import('#/views/ticket/type/index.vue'),
        meta: {
          hideInMenu: true,
          title: '工单类型列表',
        },
        name: 'TicketTypeList',
        path: '',
      },
    ],
  },
  {
    meta: {
      icon: 'lucide:timer',
      title: 'SLA配置',
    },
    name: 'TicketSlaConfig',
    path: '/ticket/sla-config',
    children: [
      {
        component: () => import('#/views/ticket/sla-config/index.vue'),
        meta: {
          hideInMenu: true,
          title: 'SLA配置列表',
        },
        name: 'TicketSlaConfigList',
        path: '',
      },
    ],
  },
];

export default ticketRoutes;
