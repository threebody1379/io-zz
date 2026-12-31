import type { RouteRecordStringComponent } from '@vben/types';

/**
 * 会员中心（member-server）菜单
 * @description accessMode=backend 时菜单完全由 /iam/mine/resource 下发，
 * 后端未下发会员中心菜单树时（如新环境未执行菜单 SQL），在菜单请求返回后补充这棵静态菜单；
 * 一旦后端下发了 path=/member 的菜单（iam_resource id=167），本文件不再追加，避免重复。
 * 页面组件按 {path}/index 约定解析到 src/views{path}/index.vue。
 */
const memberMenus: RouteRecordStringComponent[] = [
  {
    component: '',
    meta: {
      icon: 'lucide:users-round',
      order: 91,
      title: '会员中心',
    },
    name: 'MemberCenter',
    path: '/member',
    redirect: '/member/core',
    children: [
      {
        component: '/member/core/index',
        meta: { icon: 'lucide:contact', title: '会员列表', order: 1 },
        name: 'MemberCenterCore',
        path: '/member/core',
      },
      {
        component: '/member/core/category/index',
        meta: { icon: 'lucide:folder-tree', title: '会员分类', order: 2 },
        name: 'MemberCenterCategory',
        path: '/member/core/category',
      },
      {
        component: '/member/point-rule/index',
        meta: { icon: 'lucide:coins', title: '积分规则', order: 3 },
        name: 'MemberCenterPointRule',
        path: '/member/point-rule',
      },
      {
        component: '/member/benefit-rule/index',
        meta: { icon: 'lucide:gift', title: '权益规则', order: 4 },
        name: 'MemberCenterBenefitRule',
        path: '/member/benefit-rule',
      },
      {
        component: '/member/benefit/index',
        meta: { icon: 'lucide:badge-check', title: '权益', order: 5 },
        name: 'MemberCenterBenefit',
        path: '/member/benefit',
      },
      {
        component: '/member/coupon-template/index',
        meta: { icon: 'lucide:ticket-percent', title: '优惠券模板', order: 6 },
        name: 'MemberCenterCouponTemplate',
        path: '/member/coupon-template',
      },
      {
        component: '/member/coupon/index',
        meta: { icon: 'lucide:ticket', title: '会员优惠券', order: 7 },
        name: 'MemberCenterCoupon',
        path: '/member/coupon',
      },
    ],
  },
];

/**
 * 清理历史库中仍挂在 ECS 下的会员菜单（后端菜单数据可能尚未迁移）。
 */
function removeLegacyMemberMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  return menus
    .filter((menu) => !menu.path?.startsWith('/ecs/member'))
    .map((menu) =>
      menu.children
        ? { ...menu, children: removeLegacyMemberMenus(menu.children) }
        : menu,
    )
    .filter((menu) => !menu.children || menu.children.length > 0);
}

/**
 * 合并后端菜单与会员中心静态菜单
 * @description 先剔除旧 ECS 会员菜单，后端下发 /member 后以服务端菜单为准，保证菜单权限仍由后端控制。
 */
export function mergeMemberMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  const cleaned = removeLegacyMemberMenus(menus);
  if (cleaned.some((item) => item.path === '/member')) {
    return cleaned;
  }
  return [...cleaned, ...memberMenus];
}
