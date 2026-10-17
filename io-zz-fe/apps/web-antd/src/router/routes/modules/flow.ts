import type { RouteRecordRaw } from 'vue-router';

/**
 * 流程中心 > 模板 > 表单管理/分类管理/流程定义（开发/测试临时入口）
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
    component: () => import('#/views/flow/template/template/index.vue'),
    meta: {
      icon: 'lucide:workflow',
      title: '流程定义',
    },
    name: 'FlowTemplate',
    path: '/flow/template',
  },
];

export default flowRoutes;
