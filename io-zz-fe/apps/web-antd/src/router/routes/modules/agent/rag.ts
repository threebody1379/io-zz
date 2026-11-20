import type { RouteRecordRaw } from 'vue-router';

/**
 * 知识域隐藏页：知识库召回测试。
 * 主菜单由后端 /iam/mine/resource 下发；该页不在资源树中，由 router/guard.ts 始终注册。
 */
const agentRagRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/rag/knowledge/recall-test.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:search',
      title: '知识库召回测试',
    },
    name: 'AgentKnowledgeRecallTest',
    path: '/agent/rag/knowledge/recall-test',
  },
];

export default agentRagRoutes;
