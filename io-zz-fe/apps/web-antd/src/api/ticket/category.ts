import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/**
 * 工单分类模块接口
 * @description 对接 ticket-server /ticket/category/**；
 * 分类为租户内树形基础数据，不再是固定枚举。
 * - parentId 指向上级分类（根节点不传/为空），idPath 为分号包裹且含自身的祖先链
 * - /tree 支持 rootId + direction 取祖先链或子树，不传 direction 返回全量树
 * - upsert 幂等：带 id 更新，不带 id 新增；编辑可变更上级，后端负责防环与路径刷新
 */
const CATEGORY_OPTIONS_PATH = '/ticket/category/web-options';

/** 工单分类实体 */
export interface TicketCategoryDTO extends BaseDTO {
  /** 分类编码（租户内唯一，新增可留空由后端生成） */
  code?: string;
  /** 分类名称 */
  name: string;
  /** 上级分类ID，null/undefined 表示顶级分类 */
  parentId?: null | number;
  /** id路径，分号包裹且含自身的祖先链，如 ;1;2; */
  idPath?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 子分类列表（tree 接口返回时递归填充） */
  children?: TicketCategoryDTO[];
}

/** 工单分类树节点 */
export type TicketCategoryTreeNode = TicketCategoryDTO;

/** 工单分类查询参数 */
export interface TicketCategoryQuery extends PageParams {
  id?: number;
  code?: string;
  name?: string;
  parentId?: number;
  status?: EnableStatus;
  /** 树查询根节点父ID */
  rootId?: number;
  /** 树查询方向：按 rootId 取祖先链或子树 */
  direction?: 'ASCENDANT' | 'DESCENDANTS';
  limitSize?: number;
}

/** 工单分类新增/修改参数 */
export interface TicketCategoryUpsertParams extends BaseUpsertParams {
  /** 新增可留空由后端生成；编辑时后端保持原值 */
  code?: string;
  /** 分类名称（必填） */
  name: string;
  parentId?: null | number;
  priority?: number;
  status?: EnableStatus;
}

/** 分类字典（web-options） */
async function categoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(CATEGORY_OPTIONS_PATH);
}

/** 分页查询工单分类 */
export async function getTicketCategoryPageApi(params: TicketCategoryQuery) {
  return requestClient.post<PageResult<TicketCategoryDTO>>('/ticket/category/page', params);
}

/** 列表查询工单分类 */
export async function getTicketCategoryListApi(params?: Partial<TicketCategoryQuery>) {
  return requestClient.post<TicketCategoryDTO[]>('/ticket/category/list', params ?? {});
}

/** 分类树 */
export async function getTicketCategoryTreeApi(params?: Partial<TicketCategoryQuery>) {
  return requestClient.post<TicketCategoryTreeNode[]>('/ticket/category/tree', params ?? {});
}

/** 分类详情 */
export async function getTicketCategoryDetailApi(id: number) {
  return requestClient.post<TicketCategoryDTO>('/ticket/category/detail', { id });
}

/** 新增/修改分类（幂等 upsert） */
export async function upsertTicketCategoryApi(params: TicketCategoryUpsertParams) {
  return requestClient.post<{ category: TicketCategoryDTO }>('/ticket/category/upsert', params);
}

/** 分类状态下拉选项（web-options 缓存，含内置兜底） */
export function getTicketCategoryStatusOptions(): Promise<WebOption[]> {
  const CATEGORY_STATUS_OPTIONS: WebOption[] = [
    { code: 'ENABLE', name: '启用' },
    { code: 'DISABLE', name: '禁用' },
  ];
  return cachedWebOptions(CATEGORY_OPTIONS_PATH, categoryWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : CATEGORY_STATUS_OPTIONS))
    .catch(() => CATEGORY_STATUS_OPTIONS);
}
