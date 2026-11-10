import type { RouteRecordRaw } from 'vue-router';

/**
 * 报表中心本地开发入口
 * @description 菜单已写入后端资源表（M：报表中心 /report，C：报表设计器 /report/designer），
 * 生产环境由 /mine/resource 动态下发，本地静态路由需清空以免与后端菜单重复注册同一 path。
 * 视图目录：report/designer
 */
const reportRoutes: RouteRecordRaw[] = [];

export default reportRoutes;
