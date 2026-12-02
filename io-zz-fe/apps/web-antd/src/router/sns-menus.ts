import type { RouteRecordStringComponent } from '@vben/types';

/**
 * SNS 业务域菜单（对接 sns-server）
 * @description accessMode=backend 时菜单由 /iam/mine/resource 下发；
 * 后端未下发社交中心菜单树时（如新环境未执行菜单 SQL），在菜单请求返回后补充这棵静态菜单；
 * 一旦后端下发了 path=/sns 的菜单，本文件不再追加，保证菜单权限仍由后端控制。
 * 页面组件按 {path}/index 约定解析到 src/views{path}/index.vue。
 */
const snsMenus: RouteRecordStringComponent[] = [
  {
    component: '',
    meta: {
      icon: 'lucide:share-2',
      order: 95,
      title: '社交中心',
    },
    name: 'SnsCenter',
    path: '/sns',
    redirect: '/sns/account',
    children: [
      {
        component: '/sns/account/index',
        meta: { icon: 'lucide:at-sign', title: '账号管理', order: 1 },
        name: 'SnsAccount',
        path: '/sns/account',
      },
      {
        component: '/sns/fan/index',
        meta: { icon: 'lucide:users', title: '粉丝管理', order: 2 },
        name: 'SnsFan',
        path: '/sns/fan',
      },
      {
        component: '/sns/message/index',
        meta: { icon: 'lucide:message-circle', title: '私信管理', order: 3 },
        name: 'SnsMessage',
        path: '/sns/message',
      },
      {
        component: '/sns/analysis/index',
        meta: {
          icon: 'lucide:chart-no-axes-column',
          title: '分析快照',
          order: 4,
        },
        name: 'SnsAnalysis',
        path: '/sns/analysis',
      },
      {
        component: '/sns/article/index',
        meta: { icon: 'lucide:file-text', title: '文章管理', order: 5 },
        name: 'SnsArticle',
        path: '/sns/article',
      },
      {
        component: '/sns/im/index',
        meta: { icon: 'lucide:message-square', title: '内部消息', order: 6 },
        name: 'SnsIm',
        path: '/sns/im',
      },
      {
        component: '/sns/im-audit/index',
        meta: { icon: 'lucide:shield-check', title: '聊天审计', order: 7 },
        name: 'SnsImAudit',
        path: '/sns/im-audit',
      },
    ],
  },
];

export function mergeSnsMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  if (menus.some((item) => item.path === '/sns')) {
    return menus;
  }
  return [...menus, ...snsMenus];
}
