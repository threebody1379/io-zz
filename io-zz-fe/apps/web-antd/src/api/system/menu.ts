import type { RouteRecordStringComponent } from '@vben/types';

import { useAccessStore } from '@vben/stores';

import { requestClient } from '#/api/request';

/**
 * iam-server /mine/resource 返回的资源树节点
 * resourceType: M=目录 C=菜单 F=功能点（按钮等，不生成页面）
 * 外链菜单（EXTERNAL_LINK）：菜单管理中将资源标记为“外链”后，path 为完整外部地址
 * （如 https://github.com/xxx），前端据此识别
 */
interface ResourceTreeNode {
  children?: ResourceTreeNode[];
  /** 已启用特性（后端由 feature 位掩码派生），含 EXTERNAL_LINK 表示外链菜单 */
  features?: string[];
  icon?: string;
  id: number;
  name: string;
  parentId: number;
  path?: string;
  permission?: string;
  priority?: number;
  resourceType: 'C' | 'F' | 'M';
}

/** 外链特性值（对应后端 Resource.Feature.EXTERNAL_LINK） */
const EXTERNAL_LINK = 'EXTERNAL_LINK';

/**
 * 后端无前缀图标名 → iconify 图标映射（未收录的图标不展示）
 */
const ICON_MAP: Record<string, string> = {
  client: 'lucide:monitor',
  home: 'lucide:house',
  lock: 'lucide:lock',
  menu: 'lucide:menu',
  org: 'lucide:building-2',
  post: 'lucide:briefcase',
  role: 'lucide:shield',
  setting: 'lucide:settings',
  user: 'lucide:users',
};

function normalizeIcon(icon?: string): string | undefined {
  if (!icon) {
    return undefined;
  }
  // 已经是 iconify 格式（含命名空间前缀），直接使用
  if (icon.includes(':')) {
    return icon;
  }
  return ICON_MAP[icon];
}

/**
 * 收集资源树上全部权限码（M/C/F 节点），供按钮级权限判断使用
 */
function collectPermissions(nodes: ResourceTreeNode[]): string[] {
  const codes: string[] = [];
  const walk = (list: ResourceTreeNode[]) => {
    for (const node of list) {
      if (node.permission) {
        codes.push(node.permission);
      }
      if (node.children) {
        walk(node.children);
      }
    }
  };
  walk(nodes);
  return codes;
}

/**
 * 查找路由树中第一个叶子页面（无子路由且非外链）的绝对路径
 * @description 外链菜单（meta.link）无本地页面，不应作为目录的重定向目标
 */
export function findFirstLeafPath(
  routes: RouteRecordStringComponent[],
): string {
  for (const route of routes) {
    if (route.children?.length) {
      const childPath = findFirstLeafPath(route.children);
      if (childPath) {
        return childPath;
      }
    } else if (route.path && !route.meta?.link) {
      return route.path;
    }
  }
  return '';
}

/**
 * 将后端资源树转换为 vben 后端动态路由（RouteRecordStringComponent）结构：
 * - M/C 类型生成路由与菜单，F（功能点）不生成页面，仅作为权限码收集
 * - C 类型页面组件约定为 {path}/index，对应 src/views{path}/index.vue
 * - C 类型且 features 含 EXTERNAL_LINK（后端资源标记为“外链”）时按外链菜单处理：
 *   不映射本地页面，点击后由 vben 菜单导航新开浏览器标签页（meta.link）
 */
function convertResourceTreeToRoutes(
  nodes: ResourceTreeNode[],
): RouteRecordStringComponent[] {
  const routes: RouteRecordStringComponent[] = [];

  for (const node of nodes) {
    // 功能点（按钮权限）不参与路由/菜单渲染
    if (node.resourceType === 'F') {
      continue;
    }

    const isPage = node.resourceType === 'C';
    // 外链菜单：features 含 EXTERNAL_LINK（菜单管理中标记“外链”），path 为完整外部地址
    const isExternal =
      isPage && (node.features?.includes(EXTERNAL_LINK) ?? false);
    const icon = normalizeIcon(node.icon);

    const route: RouteRecordStringComponent = {
      // 外链菜单无本地页面，不按 {path}/index 解析视图（component 置空）
      component: isPage && !isExternal ? `${node.path}/index` : '',
      meta: {
        order: node.priority ?? 0,
        title: node.name,
        ...(icon ? { icon } : {}),
        // 外链地址：菜单点击时新开浏览器标签页（由 vben useNavigation 的 meta.link 分支处理）
        ...(isExternal ? { link: node.path as string } : {}),
      },
      name: String(node.id),
      // URL 不是合法的 vue-router 路径，外链菜单改用节点 ID 生成本地占位路径；
      // 该路径不可访问（component 为空），实际跳转由 meta.link 接管
      path: isExternal ? `/${node.id}` : (node.path || ''),
    };

    const childRoutes = convertResourceTreeToRoutes(node.children ?? []);
    if (childRoutes.length > 0) {
      route.children = childRoutes;
      // 目录默认重定向到第一个可访问子页面，避免直接访问目录无内容
      const firstChildPath = findFirstLeafPath(childRoutes);
      if (firstChildPath) {
        route.redirect = firstChildPath;
      }
    }

    routes.push(route);
  }

  return routes;
}

/**
 * 获取当前用户菜单（资源树）
 * @description 请求 POST /mine/resource，并完成：
 * 1. 收集权限码写入 accessStore（登录/刷新页面时自动同步）
 * 2. 转换后端资源树为 vben 动态路由结构
 * （accessMode=backend 后菜单完全由后端下发，登录落地页取后端第一个菜单，
 * 故不再回填 userInfo.homePath）
 */
export async function getAllMenusApi() {
  const resourceTree =
    await requestClient.post<ResourceTreeNode[]>('/iam/mine/resource');

  const accessStore = useAccessStore();
  accessStore.setAccessCodes(collectPermissions(resourceTree));

  return convertResourceTreeToRoutes(resourceTree);
}
