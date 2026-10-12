import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > 知识域（rag / knowledge）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）。
 * 视图目录：agent/rag/{knowledge, document, data-source, collection}
 */
const agentRagRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/rag/knowledge/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:book-open',
      title: '知识库管理',
    },
    name: 'AgentKnowledge',
    path: '/agent/rag/knowledge',
  },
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
  {
    component: () => import('#/views/agent/rag/document/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:file-text',
      title: '知识文档管理',
    },
    name: 'AgentKnowledgeDocument',
    path: '/agent/rag/document',
  },
  {
    component: () => import('#/views/agent/rag/data-source/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:database',
      title: '知识数据源管理',
    },
    name: 'AgentKnowledgeDataSource',
    path: '/agent/rag/data-source',
  },
  {
    component: () => import('#/views/agent/rag/collection/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:layers',
      title: '知识集合管理',
    },
    name: 'AgentKnowledgeCollection',
    path: '/agent/rag/collection',
  },
];

export default agentRagRoutes;
