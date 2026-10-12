import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > 智能体管理（agent-dsl）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）。
 * 视图目录：agent/agent/dsl/{index,detail,upsert}
 */
const agentDslRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/agent/dsl/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:bot',
      title: '智能体管理',
    },
    name: 'AgentDsl',
    path: '/agent/dsl',
  },
];

export default agentDslRoutes;
