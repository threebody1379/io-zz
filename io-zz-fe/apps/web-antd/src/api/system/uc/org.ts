import type { BaseDTO, BaseUpsertParams, EnableStatus } from '../../common';
import type { UserDTO } from './user';

import { requestClient } from '#/api/request';

/**
 * 组织部门（Org）模块接口
 * @description 对接 uc-server /org/**：
 * - 列表以树形展示、不分页：POST /org/tree 一次性返回嵌套 children 的整棵树
 * - /org/tree 支持 name 过滤（已实测）；org 无 web-options 接口，
 *   状态等枚举用 common.ts 内置字典（EnableStatus → ENABLE_STATUS_OPTIONS）
 * - 注意：/org/tree 节点为精简 VO，不带 code/mobile/email/address 等字段；
 *   如需在树节点展示部门编码，配合 /org/list（带 code）按 id 补齐
 * - /org/upsert 幂等：带 id 更新，不带 id 新增；审计字段规范同 common.ts
 *   （创建人/时间、修改人/时间一律不传，由后端注入）
 * - 注意：后端当前未提供删除接口，页面不提供删除入口
 */

/** 组织部门实体（POST /org/detail、/org/list 返回） */
export interface OrgDTO extends BaseDTO {
  /** 部门编码（如 IT） */
  code?: string;
  /** 部门名称 */
  name: string;
  /** 上级部门 ID（null/0 或缺失表示顶级） */
  parentId?: null | number;
  /** 状态（EnableEnum：启用/禁用） */
  status?: EnableStatus;
  /** 祖先链路径，如 ";1;2;" */
  idPath?: string;
  /** 排序优先级，越小越靠前 */
  priority?: number;
  /** 联系电话 */
  mobile?: string;
  /** 邮箱 */
  email?: string;
  /** 地址 */
  address?: string;
  /** 部门主管用户 ID（流程审批人规则「部门主管」的解析依据） */
  leaderId?: null | number;
  /** 部门主管信息（查询带 needLeader=true 时由后端 assemble 回填，直接返回用户 DTO） */
  leader?: null | UserDTO;
  /** 上级部门对象（POST /org/detail 带 needParent=true 时返回） */
  parent?: null | OrgDTO;
}

/** 组织部门树节点（POST /org/tree 返回，children 递归嵌套） */
export interface OrgTreeNode extends OrgDTO {
  children?: OrgTreeNode[];
}

/** 组织部门树查询参数 */
export interface OrgTreeQuery {
  /** 部门名称（模糊过滤，已实测支持） */
  name?: string;
  /** 状态过滤（EnableEnum：启用/禁用） */
  status?: EnableStatus;
  /** 是否回填部门主管（leader），true 时节点直接带主管信息，无需再查 /org/list */
  needLeader?: boolean;
  /** 子树根部门 ID（不传返回整棵树） */
  rootId?: number;
  /**
   * 按 rootId 取祖先链或子树（不为空时 rootId 必填）
   * @description DESCENDANTS=rootId 及其全部子孙；ASCENDANT=rootId 到顶级祖先的链路
   */
  direction?: 'ASCENDANT' | 'DESCENDANTS';
}

/** 组织部门详情参数 */
export interface OrgDetailParams {
  /** 部门 ID */
  id: number;
  /** 是否返回上级部门对象（parent 字段），为 true 时后端会查出 parent */
  needParent?: boolean;
  /** 是否回填部门主管（leader 字段） */
  needLeader?: boolean;
}

/** 组织部门平铺列表查询参数 */
export interface OrgListQuery {
  /** 部门名称（模糊查询，nameLike 参数） */
  nameLike?: string;
  /** 是否回填部门主管（leader 字段） */
  needLeader?: boolean;
}

/**
 * 组织部门新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）
 */
export interface OrgUpsertParams extends BaseUpsertParams {
  /** 部门名称（新增/修改均必填，后端校验提示"部门名称不能为空"） */
  name: string;
  /** 部门编码 */
  code?: string;
  /** 上级部门 ID（不传表示顶级） */
  parentId?: number;
  /** 排序优先级 */
  priority?: number;
  /** 状态（EnableEnum），不传默认启用 */
  status?: EnableStatus;
  /** 联系电话 */
  mobile?: string;
  /** 邮箱 */
  email?: string;
  /** 地址 */
  address?: string;
  /**
   * 部门主管用户 ID
   * @description 传 ID 表示设置；清空请用 updateNullFields: ['leaderId']，缺省表示不修改
   */
  leaderId?: null | number;
  /**
   * 需要显式置空的字段（Java 属性名）
   * @description updateById 忽略 null 字段，字段需置空时在此声明，如 ['leaderId']；后端会转列名后单独 update
   */
  updateNullFields?: string[];
}

/**
 * 组织部门树（列表，不分页）
 * @description POST /org/tree：返回整棵部门树，children 嵌套
 */
export async function getOrgTreeApi(params?: OrgTreeQuery) {
  return requestClient.post<OrgTreeNode[]>('/uc/org/tree', params ?? {});
}

/**
 * 组织部门详情
 * @description POST /org/detail；传 needParent=true 时返回 parent 上级部门对象
 */
export async function getOrgDetailApi(params: OrgDetailParams) {
  return requestClient.post<OrgDTO>('/uc/org/detail', params);
}

/**
 * 组织部门平铺列表
 * @description POST /org/list，返回 OrgDTO[]（不含 children）；
 * 传 nameLike 按部门名称模糊查询
 */
export async function getOrgListApi(params?: OrgListQuery) {
  return requestClient.post<OrgDTO[]>('/uc/org/list', params ?? {});
}

/**
 * 新增/修改组织部门（幂等 upsert）
 * @description POST /org/upsert：带 id 更新，不带 id 新增
 */
export async function upsertOrgApi(params: OrgUpsertParams) {
  return requestClient.post<void>('/uc/org/upsert', params);
}
