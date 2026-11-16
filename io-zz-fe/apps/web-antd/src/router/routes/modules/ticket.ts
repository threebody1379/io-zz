import type { RouteRecordRaw } from 'vue-router';

/**
 * 工单系统：工单主档（建单 / 流转 / 统计）+ 班组管理（班组与成员）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 *
 * 工单菜单约定（与后端资源树对应）：
 * - 工单管理：父级菜单，path=/ticket → views/ticket/ticket/index.vue（列表页）
 * - 班组管理：path=/ticket-group → views/ticket/group/index.vue（列表页）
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
      icon: 'lucide:users',
      title: '班组管理',
    },
    name: 'TicketGroup',
    path: '/ticket-group',
    children: [
      {
        component: () => import('#/views/ticket/group/index.vue'),
        meta: {
          hideInMenu: true,
          title: '班组列表',
        },
        name: 'TicketGroupList',
        path: '',
      },
    ],
  },
];

export default ticketRoutes;
