import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > 智能体绑定 Skill/Tool（独立页面）
 * @description 从智能体列表「绑定 Skill/Tool」列进入，以两个 Tab 分别展示当前智能体已绑定的技能与工具。
 * 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口。
 */
const agentDslBindingRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/agent/dsl/binding.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:link',
      title: '绑定 Skill/Tool',
    },
    name: 'AgentDslBinding',
    path: '/agent/dsl/binding',
  },
];

export default agentDslBindingRoutes;
