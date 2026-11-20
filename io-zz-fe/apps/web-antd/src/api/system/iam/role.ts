import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../../common';

import type { ResourceDTO } from './resource';
import type { AccountDTO } from './account';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 角色（Role）模块接口
 * @description 对接 iam-server /role/**（permission 模块，实体 iam_role）：
 * - 角色以树形层级组织（parentId/idPath），列表按树展示：POST /role/tree
 * - /role/tree 返回精简树节点（含实体全部字段但无 resourceIds/resources），
 *   列表展示无需权限明细，可直接使用
 * - name 查询为精确匹配（后端 CriteriaField 默认 EQ），树量不大，
 *   页面按名称/状态在本地过滤
 * - /role/detail 传 needResourceIds/needResources 才会携带权限资源
 * - /role/upsert 幂等：带 id 更新，不带 id 新增；resourceIds 全量替换；
 *   enabledFeatures/disabledFeatures 基于现有值叠加/移除特性位
 * - 新增/编辑不传审计字段（creator/createTime/modifier/modifyTime 等），由后端注入
 * - 角色量统计走 POST /role/stat：过滤字段与列表查询一致 + stat 聚合配置，
 *   用法同 /account-session/stat
 */

/** 角色数据范围（对应后端 Role.DataScopeType，desc 即中文名） */
export type DataScopeType = 'ALL' | 'CUSTOM' | 'DEPT' | 'DEPT_AND_CHILD' | 'SELF';

/** 角色特性（对应后端 Role.Feature 位掩码，仅超级管理员） */
export type RoleFeature = 'SUPER_ADMIN';

/** 角色实体/DTO（POST /role/detail、/role/list、/role/tree 返回） */
export interface RoleDTO extends BaseDTO {
  /** 角色名称 */
  name: string;
  /** 角色编码（用户输入，如 admin） */
  code?: string;
  /** 父角色 ID（null/缺失表示顶级角色） */
  parentId?: null | number;
  /** 祖先链路径，如 ";1;2;" */
  idPath?: string;
  /** 排序优先级，越小越靠前 */
  priority?: number;
  /** 状态（EnableEnum：启用/停用） */
  status?: EnableStatus;
  /** 数据范围（ALL/DEPT/DEPT_AND_CHILD/CUSTOM/SELF） */
  dataScope?: DataScopeType;
  /** 自定义数据范围时选中的组织部门 ID 集合 */
  dataScopeOrgIds?: number[];
  /** 已启用的特性集合（后端由 feature 位掩码派生），如 ['SUPER_ADMIN'] */
  features?: string[];
  /** 已授权的资源 ID 集合（needResourceIds=true 时返回） */
  resourceIds?: number[];
  /** 已授权的资源列表（needResources=true 时返回，平铺） */
  resources?: ResourceDTO[];
  /** 角色下的账号（needAccounts=true 时返回，直接为账号 DTO） */
  accounts?: AccountDTO[];
  /** 子角色列表（tree 接口返回时递归填充） */
  children?: RoleDTO[];
}

/** 角色树节点（POST /role/tree 返回，children 递归嵌套） */
export type RoleTreeNode = RoleDTO;

/** 角色列表/树查询参数（后端 ListReq/TreeReq，字段为空时后端按无过滤处理） */
export interface RoleQuery {
  /** 角色 ID */
  id?: number;
  /** 角色名称（后端为精确匹配，列表页建议本地过滤） */
  name?: string;
  /** 角色编码 */
  code?: string;
  /** 父角色 ID */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 数据范围 */
  dataScope?: DataScopeType;
  /** 是否携带已授权资源 ID（resourceIds） */
  needResourceIds?: boolean;
  /** 是否携带已授权资源列表（resources） */
  needResources?: boolean;
  /** 是否携带角色下的账号（accounts） */
  needAccounts?: boolean;
  /** 子树根父 ID（传 parentId 返回以该节点直接子节点为根的子孙树） */
  rootId?: number;
  /**
   * 按 rootId 取祖先链或子树（不为空时 rootId 必填）
   * @description DESCENDANTS=rootId 及其全部子孙；ASCENDANT=rootId 到顶级祖先的链路
   */
  direction?: 'ASCENDANT' | 'DESCENDANTS';
  /** 返回条数上限（后端默认 200） */
  limitSize?: number;
}

/** 角色分页查询参数 */
export interface RolePageQuery extends RoleQuery, PageParams {
  /** 排序（如 ["idPath__ASC", "priority__ASC"]） */
  sort?: string[];
}

/** 角色新增/修改参数 */
export interface RoleUpsertParams extends BaseUpsertParams {
  /** 角色名称（必填，后端校验"角色名称不能为空"） */
  name: string;
  /** 角色编码（新增时后端校验唯一性） */
  code?: string;
  /** 父角色 ID（不传表示顶级） */
  parentId?: number;
  /** 排序优先级 */
  priority?: number;
  /** 状态（EnableEnum），不传默认启用 */
  status?: EnableStatus;
  /** 数据范围（ALL/DEPT/DEPT_AND_CHILD/CUSTOM/SELF） */
  dataScope?: DataScopeType;
  /** CUSTOM 数据范围时选中的组织部门 ID 集合 */
  dataScopeOrgIds?: number[];
  /** 已授权资源 ID 集合（全量替换：传入即覆盖既有授权） */
  resourceIds?: number[];
  /** 本次需要启用的特性（基于现有值叠加），如 ['SUPER_ADMIN'] */
  enabledFeatures?: string[];
  /** 本次需要关闭的特性（基于现有值移除），如 ['SUPER_ADMIN'] */
  disabledFeatures?: string[];
}

/** web-options 缓存路径 */
const ROLE_OPTIONS_PATH = '/iam/role/web-options';

/** 数据范围内置兜底字典（与后端 Role.DataScopeType 的 desc 一致） */
export const DATA_SCOPE_OPTIONS: WebOption[] = [
  { code: 'ALL', name: '所有数据' },
  { code: 'DEPT', name: '本部门数据' },
  { code: 'DEPT_AND_CHILD', name: '本部门及子部门数据' },
  { code: 'CUSTOM', name: '自定义数据' },
  { code: 'SELF', name: '仅本人数据' },
];

/** 角色特性内置兜底字典（与后端 Role.Feature 的 desc 一致） */
export const ROLE_FEATURE_OPTIONS: WebOption[] = [
  { code: 'SUPER_ADMIN', name: '超级管理员' },
];

/**
 * 角色字典（web-options）
 * @description POST /role/web-options，返回 { statuses, dataScopes, features }
 */
async function roleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(ROLE_OPTIONS_PATH);
}

/** 角色状态下拉选项（/role/web-options statuses，失败用内置字典兜底） */
export function getRoleStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ROLE_OPTIONS_PATH, roleWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 数据范围下拉选项（/role/web-options dataScopes，失败用内置字典兜底） */
export function getRoleDataScopeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ROLE_OPTIONS_PATH, roleWebOptionsApi)
    .then((groups) =>
      groups.dataScopes?.length ? groups.dataScopes : DATA_SCOPE_OPTIONS,
    )
    .catch(() => DATA_SCOPE_OPTIONS);
}

/** 角色特性下拉选项（/role/web-options features，失败用内置字典兜底） */
export function getRoleFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ROLE_OPTIONS_PATH, roleWebOptionsApi)
    .then((groups) =>
      groups.features?.length ? groups.features : ROLE_FEATURE_OPTIONS,
    )
    .catch(() => ROLE_FEATURE_OPTIONS);
}

/**
 * 角色分页查询
 * @description POST /role/page
 */
export async function getRolePageApi(params: RolePageQuery) {
  return requestClient.post<PageResult<RoleDTO>>('/iam/role/page', params);
}

/**
 * 角色平铺列表
 * @description POST /role/list（默认最多返回 200 条）
 */
export async function getRoleListApi(params?: RoleQuery) {
  return requestClient.post<RoleDTO[]>('/iam/role/list', params ?? {});
}

/**
 * 角色树
 * @description POST /role/tree，返回后端组装的树（children 递归嵌套）；
 * 树节点为精简 VO（无 resourceIds/resources），列表展示可直接使用
 */
export async function getRoleTreeApi(params?: RoleQuery) {
  return requestClient.post<RoleTreeNode[]>('/iam/role/tree', params ?? {});
}

/**
 * 角色详情
 * @description POST /role/detail；请求默认携带 needResourceIds，
 * 展示资源名称明细时传 needResources=true 由 resources 字段返回
 */
export async function getRoleDetailApi(
  id: number,
  opts?: { needResources?: boolean },
) {
  return requestClient.post<RoleDTO>('/iam/role/detail', {
    id,
    needResourceIds: true,
    needResources: opts?.needResources ?? false,
  });
}

/**
 * 新增/修改角色（幂等 upsert）
 * @description POST /role/upsert：带 id 更新，不带 id 新增；
 * resourceIds 全量替换角色已授权资源；请求体仅含业务字段，审计字段由后端注入
 */
export async function upsertRoleApi(params: RoleUpsertParams) {
  return requestClient.post<{ role: RoleDTO }>('/iam/role/upsert', params);
}

/** 统计指标项（聚合方式 + 参与聚合的字段 + 结果别名） */
export interface RoleStatItem {
  /** 结果字段别名（作为返回 JSON 的 key，建议显式指定便于前端取值） */
  alias?: string;
  /** 参与聚合的字段（如按角色主键计数传 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN，对应后端 StatType 枚举） */
  statType: string;
}

/** 单组统计配置（分组字段 + 指标集合） */
export interface RoleStatGroup {
  /** 分组字段（GroupField 结构，如 { field: 'status' } 或 { field: 'loginTime', function: 'date' }） */
  groupByFields: StatGroupField[];
  /** 聚合指标列表 */
  items: RoleStatItem[];
}

/**
 * 角色统计请求参数（POST /role/stat）
 * @description 对应后端 StatReq：过滤条件 + stat 聚合配置
 * - 过滤字段取值语义与 RoleQuery 一致（精确匹配 / 字段为空视为无过滤）
 * - stat 为分组聚合配置，与 /account-session/stat 用法一致
 */
export interface RoleStatParams {
  /** 角色 ID */
  id?: number;
  /** 角色名称（精确匹配） */
  name?: string;
  /** 角色编码 */
  code?: string;
  /** 父角色 ID */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 数据范围 */
  dataScope?: DataScopeType;
  /** 统计配置（分组字段 + 聚合指标） */
  stat: RoleStatGroup;
}

/** 角色统计结果行：分组字段值 + 各聚合指标值（未指定 alias 时 key 由后端决定） */
export interface RoleStatRow {
  [key: string]: unknown;
}

/**
 * 角色量统计（分组聚合计数）
 * @description POST /role/stat，返回按 groupByFields 分组、items 逐项聚合后的行数组；
 * 例如按状态统计角色量：stat.groupByFields=[{ field: 'status' }]、
 * items=[{ statType: 'COUNT', field: 'id', alias: 'roleCount' }]，
 * 返回形如 [{ status: 'ENABLE', roleCount: n }, { status: 'DISABLE', roleCount: m }]
 */
export async function getRoleStatApi(params: RoleStatParams) {
  return requestClient.post<RoleStatRow[]>('/iam/role/stat', params);
}
