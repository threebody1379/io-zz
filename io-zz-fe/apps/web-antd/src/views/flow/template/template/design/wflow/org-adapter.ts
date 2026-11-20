/**
 * wflow 设计器组织架构适配层
 * @description wflow 的人员选择器按 { id, name, type, avatar } 消费组织数据，
 * 并调用 getOrgTree / getUserByName / getRole 三个方法；这里把它们映射到项目的 IAM 接口，
 * 保持设计器源码不变，只替换数据源。
 * 「工作组（ASSIGN_GROUP）」是 flow 模块自维护的用户组，走 /flow/work-group/list（只取启用中的组）
 */
import type { MdmOrgTreeNode, RoleDTO, AccountDTO, WorkGroupDTO } from '#/api';

import {
  getMdmOrgTreeApi,
  getRoleListApi,
  getAccountPageApi,
  getWorkGroupListApi,
} from '#/api';

/** 设计器期望的组织项 */
export interface WflowOrgItem {
  avatar?: string;
  id: number | string;
  name: string;
  type: 'dept' | 'group' | 'org' | 'role' | 'user';
}

/** 单次拉取的用户上限（选择器里的部门人员） */
const USER_PAGE_SIZE = 50;

function toDept(node: MdmOrgTreeNode): WflowOrgItem {
  return { id: node.id as number, name: node.name, type: 'dept' };
}

function toUser(user: AccountDTO): WflowOrgItem {
  return {
    avatar: user.avatar,
    id: user.id as number,
    name: user.nickName || user.accountName,
    type: 'user',
  };
}

function toRole(role: RoleDTO): WflowOrgItem {
  return { id: role.id as number, name: role.name, type: 'role' };
}

function toGroup(group: WorkGroupDTO): WflowOrgItem {
  return { id: group.id, name: group.name, type: 'group' };
}

/**
 * 在部门树中定位节点
 * @description 设计器传的 deptId 是上一级部门；根节点用 0 / 空值表示
 */
function findDept(
  nodes: MdmOrgTreeNode[],
  deptId?: number | string,
): null | MdmOrgTreeNode {
  if (deptId === undefined || deptId === null || deptId === '') {
    return null;
  }
  const target = String(deptId);
  for (const node of nodes) {
    if (String(node.id) === target) {
      return node;
    }
    const found = findDept(node.children ?? [], deptId);
    if (found) {
      return found;
    }
  }
  return null;
}

/** 查询某部门下的直属用户 */
async function loadUsers(deptId?: number | string): Promise<WflowOrgItem[]> {
  if (deptId === undefined || deptId === null || deptId === '') {
    return [];
  }
  const page = await getAccountPageApi({
    orgId: Number(deptId),
    page: 1,
    pageSize: USER_PAGE_SIZE,
  });
  return (page.records ?? []).map((user) => toUser(user));
}

/**
 * 组织架构列表
 * @param params deptId 当前部门；type 决定返回哪些类型（dept / user / org / role / group）
 */
export async function getOrgTree(params: {
  deptId?: number | string;
  type?: string;
}): Promise<{ data: WflowOrgItem[] }> {
  const { deptId, type } = params;
  if (type === 'role') {
    const roles = await getRoleListApi();
    return { data: (roles ?? []).map((role) => toRole(role)) };
  }
  if (type === 'group') {
    // 工作组：只列启用中的组，禁用组不参与审批人解析
    const groups = await getWorkGroupListApi({ status: 'ENABLE' });
    return { data: (groups ?? []).map((group) => toGroup(group)) };
  }

  const tree = await getMdmOrgTreeApi();
  const current = findDept(tree, deptId);
  // deptId 为空表示根层级；有值时取该部门的子部门
  const children = deptId ? (current?.children ?? []) : (tree ?? []);
  const depts = children.map((node) => toDept(node));

  if (type !== 'user' && type !== 'org') {
    return { data: depts };
  }
  const users = await loadUsers(deptId);
  return { data: [...depts, ...users] };
}

/**
 * 按关键字搜索人员
 * @description 后端 nickname 为模糊查询、accountName 为精确匹配，先按昵称查，查不到再按账号精确查
 */
export async function getUserByName(params: {
  userName?: string;
}): Promise<{ data: WflowOrgItem[] }> {
  const keyword = (params?.userName ?? '').trim();
  if (!keyword) {
    return { data: [] };
  }
  const byNickName = await getAccountPageApi({
    nickName: keyword,
    page: 1,
    pageSize: USER_PAGE_SIZE,
  });
  if ((byNickName.records ?? []).length > 0) {
    return { data: byNickName.records.map((user) => toUser(user)) };
  }
  const byUsername = await getAccountPageApi({
    page: 1,
    pageSize: USER_PAGE_SIZE,
    accountName: keyword,
  });
  return { data: (byUsername.records ?? []).map((user) => toUser(user)) };
}

/** 角色列表（部分配置面板按角色选人时使用） */
export async function getRole(): Promise<{ data: WflowOrgItem[] }> {
  const roles = await getRoleListApi();
  return { data: (roles ?? []).map((role) => toRole(role)) };
}

/** 用户所属部门（设计器暂无调用点，保留接口以兼容） */
export async function getUserDepts(
  userId: number | string,
): Promise<{ data: WflowOrgItem[] }> {
  const page = await getAccountPageApi({
    ids: [Number(userId)],
    page: 1,
    pageSize: 1,
  });
  const orgId = page.records?.[0]?.orgId;
  if (!orgId) {
    return { data: [] };
  }
  const tree = await getMdmOrgTreeApi();
  const dept = findDept(tree, orgId);
  return { data: dept ? [toDept(dept)] : [] };
}

export default {
  getOrgTree,
  getRole,
  getUserByName,
  getUserDepts,
};
