import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > 用户技能管理
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）。
 * 视图目录：agent/skill/{index,detail,upsert,upload,binding}
 * 技能绑定工具（binding）以抽屉形式嵌入技能列表页，无独立路由。
 */
const agentSkillRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/skill/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:sparkles',
      title: '用户技能管理',
    },
    name: 'AgentSkill',
    path: '/agent/skill',
  },
];

export default agentSkillRoutes;
