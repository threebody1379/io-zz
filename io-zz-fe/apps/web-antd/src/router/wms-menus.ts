import type { RouteRecordStringComponent } from '@vben/types';

/**
 * 仓储（wms-server）菜单
 * @description accessMode=backend 时菜单完全由 /iam/mine/resource 下发，
 * 后端未下发 WMS 菜单树时（如新环境未执行菜单 SQL），在菜单请求返回后补充这棵静态菜单；
 * 一旦后端下发了 path=/wms 的菜单（本地库 iam_resource id=129），本文件不再追加，避免重复。
 * 页面组件按 {path}/index 约定解析到 src/views{path}/index.vue。
 */
const wmsMenus: RouteRecordStringComponent[] = [
  {
    component: '',
    meta: {
      icon: 'lucide:warehouse',
      order: 90,
      title: '仓储管理',
    },
    name: 'Wms',
    path: '/wms',
    redirect: '/wms/inventory',
    children: [
      {
        component: '/wms/inventory/index',
        meta: { icon: 'lucide:package', title: '库存台账', order: 1 },
        name: 'WmsInventory',
        path: '/wms/inventory',
      },
      {
        component: '/wms/stock-record/index',
        meta: { icon: 'lucide:list-filter', title: '库存流水', order: 2 },
        name: 'WmsStockRecord',
        path: '/wms/stock-record',
      },
      {
        component: '/wms/stock-freeze/index',
        meta: { icon: 'lucide:snowflake', title: '冻结单', order: 3 },
        name: 'WmsStockFreeze',
        path: '/wms/stock-freeze',
      },
      {
        component: '/wms/stock-policy/index',
        meta: { icon: 'lucide:shield-check', title: '安全库存策略', order: 4 },
        name: 'WmsStockPolicy',
        path: '/wms/stock-policy',
      },
      {
        component: '/wms/warehouse/index',
        meta: { icon: 'lucide:building-2', title: '仓库管理', order: 5 },
        name: 'WmsWarehouse',
        path: '/wms/warehouse',
      },
      {
        component: '/wms/inbound/index',
        meta: { icon: 'lucide:package-plus', title: '入库单', order: 6 },
        name: 'WmsInbound',
        path: '/wms/inbound',
      },
      {
        component: '/wms/outbound/index',
        meta: { icon: 'lucide:package-minus', title: '出库单', order: 7 },
        name: 'WmsOutbound',
        path: '/wms/outbound',
      },
      {
        component: '/wms/quality/index',
        meta: { icon: 'lucide:clipboard-check', title: '质检任务', order: 8 },
        name: 'WmsQuality',
        path: '/wms/quality',
      },
      {
        component: '/wms/stock-check/index',
        meta: { icon: 'lucide:clipboard-list', title: '盘点单', order: 9 },
        name: 'WmsStockCheck',
        path: '/wms/stock-check',
      },
      {
        component: '/wms/transfer/index',
        meta: { icon: 'lucide:arrow-left-right', title: '调拨单', order: 10 },
        name: 'WmsTransfer',
        path: '/wms/transfer',
      },
    ],
  },
];

/**
 * 清理历史库中仍挂在 ECS 下的仓储菜单（后端菜单数据可能尚未迁移）。
 */
function removeLegacyWmsMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  return menus
    .filter((menu) => !menu.path?.startsWith('/ecs/wms'))
    .map((menu) =>
      menu.children
        ? { ...menu, children: removeLegacyWmsMenus(menu.children) }
        : menu,
    )
    .filter((menu) => !menu.children || menu.children.length > 0);
}

/**
 * 合并后端菜单与 WMS 静态菜单
 * @description 先剔除旧 ECS 仓储菜单，后端下发 /wms 后以服务端菜单为准，保证菜单权限仍由后端控制。
 */
export function mergeWmsMenus(
  menus: RouteRecordStringComponent[],
): RouteRecordStringComponent[] {
  const cleaned = removeLegacyWmsMenus(menus);
  if (cleaned.some((item) => item.path === '/wms')) {
    return cleaned;
  }
  return [...cleaned, ...wmsMenus];
}
