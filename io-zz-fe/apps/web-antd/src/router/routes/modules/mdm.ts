import type { RouteRecordRaw } from 'vue-router';

/**
 * 主数据中心：物料（物料主档 / 物料分类 / 扩展属性 / 计量单位）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅提供本地开发访问入口；
 * 后端资源表正式录入对应菜单后可删除。
 *
 * 菜单约定（对接 mdm-server /mdm/**）：
 * - 物料主档：path=/mdm/material → views/mdm/material/index.vue
 * - 物料分类：path=/mdm/category → views/mdm/category/index.vue
 * - 扩展属性：path=/mdm/attr → views/mdm/attr/index.vue
 * - 计量单位：path=/mdm/unit → views/mdm/unit/index.vue
 */
const mdmRoutes: RouteRecordRaw[] = [
  {
    meta: {
      icon: 'lucide:database',
      title: '主数据',
    },
    name: 'Mdm',
    path: '/mdm',
    children: [
      {
        component: () => import('#/views/mdm/material/index.vue'),
        meta: {
          icon: 'lucide:package',
          title: '物料主档',
        },
        name: 'MdmMaterial',
        path: 'material',
      },
      {
        component: () => import('#/views/mdm/category/index.vue'),
        meta: {
          icon: 'lucide:folder-tree',
          title: '物料分类',
        },
        name: 'MdmMaterialCategory',
        path: 'category',
      },
      {
        component: () => import('#/views/mdm/attr/index.vue'),
        meta: {
          icon: 'lucide:list-checks',
          title: '扩展属性',
        },
        name: 'MdmMaterialAttr',
        path: 'attr',
      },
      {
        component: () => import('#/views/mdm/unit/index.vue'),
        meta: {
          icon: 'lucide:ruler',
          title: '计量单位',
        },
        name: 'MdmUnit',
        path: 'unit',
      },
    ],
  },
];

export default mdmRoutes;
