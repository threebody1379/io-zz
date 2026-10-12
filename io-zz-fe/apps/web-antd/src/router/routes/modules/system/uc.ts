import type { RouteRecordRaw } from 'vue-router';

/**
 * 系统管理 > 用户中心模块静态路由（开发/测试临时入口）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）：
 * - /system/uc/resource：菜单管理（资源管理页）
 */
const ucRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/system/uc/resource/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:menu',
      title: '菜单管理',
    },
    name: 'SystemUcResource',
    path: '/system/uc/resource',
  },
];

export default ucRoutes;
