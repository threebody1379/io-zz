import type { RouteRecordRaw } from 'vue-router';

/**
 * 流程中心 > 模板（表单管理/分类管理/流程定义）与流程实例（发起/我的申请/待办审批）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 */
const flowRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/flow/template/category/index.vue'),
    meta: {
      icon: 'lucide:folder-tree',
      title: '流程分类',
    },
    name: 'FlowTemplateCategory',
    path: '/flow/template/category',
  },
  {
    component: () => import('#/views/flow/template/form/index.vue'),
    meta: {
      icon: 'lucide:file-text',
      title: '表单管理',
    },
    name: 'FlowTemplateForm',
    path: '/flow/template/form',
  },
  {
    component: () => import('#/views/flow/template/group/index.vue'),
    meta: {
      icon: 'lucide:users',
      title: '工作组',
    },
    name: 'FlowTemplateGroup',
    path: '/flow/template/group',
  },
  {
    component: () => import('#/views/flow/template/template/index.vue'),
    meta: {
      icon: 'lucide:workflow',
      title: '流程定义',
    },
    name: 'FlowTemplate',
    path: '/flow/template',
  },
  {
    component: () => import('#/views/flow/instance/start/index.vue'),
    meta: {
      icon: 'lucide:rocket',
      title: '发起流程',
    },
    name: 'FlowInstanceStart',
    path: '/flow/instance/start',
  },
  {
    component: () => import('#/views/flow/instance/mine/index.vue'),
    meta: {
      icon: 'lucide:file-clock',
      title: '我的申请',
    },
    name: 'FlowInstanceMine',
    path: '/flow/instance/mine',
  },
  {
    component: () => import('#/views/flow/instance/task/index.vue'),
    meta: {
      icon: 'lucide:list-checks',
      title: '待办审批',
    },
    name: 'FlowInstanceTask',
    path: '/flow/instance/task',
  },
  {
    component: () => import('#/views/flow/instance/cc/index.vue'),
    meta: {
      icon: 'lucide:send',
      title: '抄送我的',
    },
    name: 'FlowInstanceCc',
    path: '/flow/instance/cc',
  },
];

export default flowRoutes;
