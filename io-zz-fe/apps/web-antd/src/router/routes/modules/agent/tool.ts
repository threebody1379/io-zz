import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > 工具管理
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）。
 * 页面以两个 Tab 聚合展示 agent 工具：
 * - 内置工具：/tools/inner/page（运行时已注册工具，只读）
 * - MCP 工具：复用 agent/mcp/tool 组件（/mcp-tool/page，跨 Server 全部工具）
 * 视图目录：agent/tool
 */
const agentToolRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/tool/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:tool',
      title: '工具管理',
    },
    name: 'AgentTool',
    path: '/agent/tool',
  },
];

export default agentToolRoutes;
