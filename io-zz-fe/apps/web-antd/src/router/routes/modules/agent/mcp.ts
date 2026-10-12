import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > MCP Server 管理
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）。
 * 列表操作列「查看 Tools」以侧边栏抽屉打开 Tools 面板，也可经 query mcpServerId 直链。
 * 视图目录：agent/mcp/{server,tool}
 */
const agentMcpRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/mcp/server/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:server',
      title: 'MCP Server 管理',
    },
    name: 'AgentMcpServer',
    path: '/agent/mcp-server',
  },
];

export default agentMcpRoutes;