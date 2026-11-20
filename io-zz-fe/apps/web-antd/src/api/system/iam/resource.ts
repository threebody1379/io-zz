import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 资源/菜单（Resource）模块接口
 * @description 对接 iam-server /resource/**（permission 模块，实体 iam_resource）：
 * - 查询以 POST + JSON body 提交，空字段不传
 * - /resource/tree 返回后端组装好的树（children 递归嵌套）：
 *   rootId 传目录 ID 时返回该目录下以直接子节点为根的子孙树；
 *   rootId 不传时返回该应用整棵资源树（多棵树并存，顶级目录为根）
 * - /resource/upsert 幂等：带 id 更新，不带 id 新增
 * - 新增/编辑不传审计字段（creator/createTime/modifier/modifyTime 等），由后端注入
 * - 权限量统计走 POST /resource/stat：过滤字段与列表查询一致 + stat 聚合配置，
 *   用法同 /account-session/stat
 */

/** 资源类型：M=目录 C=菜单 F=按钮 */
export type ResourceType = 'C' | 'F' | 'M';

/** 资源实体 */
export interface ResourceDTO extends BaseDTO {
  /** 资源名称 */
  name: string;
  /** 父资源 ID（null/0 表示顶级） */
  parentId?: null | number;
  /** 祖先链路径，如 ";1;2;" */
  idPath?: string;
  /** 所属应用 ID */
  appId?: number;
  /** 排序优先级，越小越靠前 */
  priority?: number;
  /** 图标名（后端多为无命名空间的图标名） */
  icon?: string;
  /** 路由地址（外链菜单为完整外部地址） */
  path?: string;
  /** 路由参数（键值对形式，对应后端 params Map，如 { tab: 'setting' }） */
  params?: null | Record<string, string>;
  /** 资源类型（M/C/F） */
  resourceType: ResourceType;
  /** 权限标识，如 system:user:list */
  permission?: string;
  /** 状态（EnableEnum：启用/停用） */
  status?: EnableStatus;
  /** 已启用的特性集合（后端由 feature 位掩码派生），如 ['EXTERNAL_LINK'] */
  features?: string[];
  /** 子资源列表（POST /resource/tree 返回时递归填充） */
  children?: ResourceDTO[];
}

/** 资源列表查询参数（/resource/list） */
export interface ResourceListQuery {
  /** 资源名称（模糊匹配） */
  name?: string;
  /** 父资源 ID */
  parentId?: number;
  /** 所属应用 ID */
  appId?: number;
  /** 资源类型 */
  resourceType?: ResourceType;
  /** 状态 */
  status?: EnableStatus;
}

/** 资源树查询参数（/resource/tree，后端 TreeReq extends ListReq + rootId） */
export interface ResourceTreeQuery extends ResourceListQuery {
  /**
   * 子树根父 ID：传目录 ID 时返回以该目录直接子节点为根的子孙树（不含目录自身）；
   * 不传时返回该应用整棵资源树
   */
  rootId?: number;
}

/** 资源新增/修改参数 */
export interface ResourceUpsertParams extends BaseUpsertParams {
  /** 资源名称 */
  name: string;
  /** 父资源 ID */
  parentId?: number;
  /** 所属应用 ID */
  appId?: number;
  /** 排序优先级 */
  priority?: number;
  /** 图标名 */
  icon?: string;
  /** 路由地址（外链菜单为完整外部地址） */
  path?: string;
  /** 路由参数（键值对形式，对应后端 params Map） */
  params?: Record<string, string>;
  /** 本次需要启用的特性（基于现有值叠加），如 ['EXTERNAL_LINK'] */
  enabledFeatures?: string[];
  /** 本次需要关闭的特性（基于现有值移除），如 ['EXTERNAL_LINK'] */
  disabledFeatures?: string[];
  /** 资源类型 */
  resourceType: ResourceType;
  /** 权限标识 */
  permission?: string;
  /** 状态（EnableEnum，不传默认启用） */
  status?: EnableStatus;
}

/** web-options 缓存路径 */
const RESOURCE_OPTIONS_PATH = '/iam/resource/web-options';

/** 资源类型内置兜底字典 */
export const RESOURCE_TYPE_OPTIONS: WebOption[] = [
  { code: 'M', name: '目录' },
  { code: 'C', name: '菜单' },
  { code: 'F', name: '按钮' },
];

/**
 * 资源字典（web-options）
 * @description POST /resource/web-options，返回 { resourceTypes: [...], statuses: [...] }
 */
async function resourceWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(RESOURCE_OPTIONS_PATH);
}

/**
 * 资源类型下拉选项
 * @description 优先取 /resource/web-options（已缓存）；失败时使用内置字典兜底
 */
export function getResourceTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(RESOURCE_OPTIONS_PATH, resourceWebOptionsApi)
    .then((groups) =>
      groups.resourceTypes?.length
        ? groups.resourceTypes
        : RESOURCE_TYPE_OPTIONS,
    )
    .catch(() => RESOURCE_TYPE_OPTIONS);
}

/**
 * 资源状态下拉选项
 * @description 优先取 /resource/web-options 的 statuses（与类型选项共用同一缓存）；
 * 接口不可用或未返回时，使用 EnableEnum 内置字典兜底
 */
export function getResourceStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(RESOURCE_OPTIONS_PATH, resourceWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/**
 * 资源平铺列表
 * @description POST /resource/list，返回 ResourceDTO[]（平铺，无 children）
 */
export async function getResourceListApi(params?: ResourceListQuery) {
  return requestClient.post<ResourceDTO[]>('/iam/resource/list', params ?? {});
}

/**
 * 资源树
 * @description POST /resource/tree，返回后端组装的树（children 递归嵌套）：
 * - 传 { appId, rootId: 目录ID } → 该目录下子孙树（直接子节点为根）
 * - 传 { appId }（不带 rootId）→ 该应用整棵资源树
 */
export async function getResourceTreeApi(params?: ResourceTreeQuery) {
  return requestClient.post<ResourceDTO[]>('/iam/resource/tree', params ?? {});
}

/**
 * 资源详情
 * @description POST /resource/detail
 */
export async function getResourceDetailApi(id: number) {
  return requestClient.post<ResourceDTO>('/iam/resource/detail', { id });
}

/**
 * 新增/修改资源（幂等 upsert）
 * @description POST /resource/upsert：带 id 更新，不带 id 新增
 */
export async function upsertResourceApi(params: ResourceUpsertParams) {
  return requestClient.post<{ resource: ResourceDTO }>('/iam/resource/upsert', params);
}

/**
 * 状态变更（级联）
 * @description POST /resource/updateStatus，级联规则由后端保证：
 * - 目标 DISABLE：该资源及其全部子孙资源一并禁用
 * - 目标 ENABLE：该资源及其全部上级资源一并启用
 */
export async function updateResourceStatusApi(params: {
  /** 资源 ID */
  id: number;
  /** 目标状态 */
  status: EnableStatus;
}) {
  return requestClient.post<null>('/iam/resource/updateStatus', params);
}

/** 统计指标项（聚合方式 + 参与聚合的字段 + 结果别名） */
export interface ResourceStatItem {
  /** 结果字段别名（作为返回 JSON 的 key，建议显式指定便于前端取值） */
  alias?: string;
  /** 参与聚合的字段（如按资源主键计数传 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN，对应后端 StatType 枚举） */
  statType: string;
}

/** 单组统计配置（分组字段 + 指标集合） */
export interface ResourceStatGroup {
  /** 分组字段（GroupField 结构，如 { field: 'status' } 或 { field: 'loginTime', function: 'date' }） */
  groupByFields: StatGroupField[];
  /** 聚合指标列表 */
  items: ResourceStatItem[];
}

/**
 * 资源统计请求参数（POST /resource/stat）
 * @description 对应后端 StatReq：过滤条件 + stat 聚合配置
 * - 过滤字段取值语义与 ResourceListQuery 一致（精确匹配 / 字段为空视为无过滤）
 * - stat 为分组聚合配置，与 /account-session/stat 用法一致
 */
export interface ResourceStatParams {
  /** 资源名称（模糊匹配） */
  name?: string;
  /** 父资源 ID */
  parentId?: number;
  /** 所属应用 ID */
  appId?: number;
  /** 资源类型（M/C/F） */
  resourceType?: ResourceType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 统计配置（分组字段 + 聚合指标） */
  stat: ResourceStatGroup;
}

/** 资源统计结果行：分组字段值 + 各聚合指标值（未指定 alias 时 key 由后端决定） */
export interface ResourceStatRow {
  [key: string]: unknown;
}

/**
 * 权限量统计（分组聚合计数）
 * @description POST /resource/stat，返回按 groupByFields 分组、items 逐项聚合后的行数组；
 * 例如按状态统计权限量：stat.groupByFields=[{ field: 'status' }]、
 * items=[{ statType: 'COUNT', field: 'id', alias: 'resourceCount' }]，
 * 返回形如 [{ status: 'ENABLE', resourceCount: n }, { status: 'DISABLE', resourceCount: m }]
 */
export async function getResourceStatApi(params: ResourceStatParams) {
  return requestClient.post<ResourceStatRow[]>('/iam/resource/stat', params);
}

/**
 * 收集树中所有节点 ID（用于表格展开全部）
 */
export function collectResourceIds(nodes: ResourceDTO[]): number[] {
  const ids: number[] = [];
  const walk = (list: ResourceDTO[]) => {
    for (const node of list) {
      ids.push(node.id);
      if (node.children?.length) {
        walk(node.children);
      }
    }
  };
  walk(nodes);
  return ids;
}
