import type { RouteRecordRaw } from 'vue-router';

/**
 * Agent > 模型管理（厂商 / 凭证 / 模型）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）。
 * 后端业务域为 /model/**（厂商 vendor → 凭证 credential → 模型 model 三级从属），前端模块同步命名 model。
 * 列表操作列「模型管理 / 开始会话」以侧边栏抽屉或独立页打开从属页面，也可经 query credentialId 直链。
 * 后端实体为 凭证（credential，原 provider 更名），承载单一 apiKey，不再有独立密钥模块。
 * 视图目录：agent/model/{credential,model,vendor}
 */
const agentModelRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/agent/model/credential/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:box',
      title: 'LLM 凭证管理',
    },
    name: 'AgentModel',
    path: '/agent/model',
  },
  {
    component: () => import('#/views/agent/model/vendor/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:factory',
      title: '模型厂商管理',
    },
    name: 'AgentModelVendor',
    path: '/agent/model/vendor',
  },
];

export default agentModelRoutes;
