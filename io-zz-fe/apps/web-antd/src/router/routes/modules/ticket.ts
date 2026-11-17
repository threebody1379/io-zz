import type { RouteRecordRaw } from 'vue-router';

/**
 * 工单系统：工单主档（建单 / 流转 / 统计）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 *
 * 工单菜单约定（与后端资源树对应）：
 * - 工单管理：父级菜单，path=/ticket → views/ticket/ticket/index.vue（列表页）
 * - 工单类型：path=/ticket/type → views/ticket/type/index.vue（列表页）
 * - SLA 配置：path=/ticket/sla-config → views/ticket/sla-config/index.vue（列表页）
 * - 工作组维护复用 flow 的 /flow/template/group，ticket 域不再单独提供组管理入口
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
