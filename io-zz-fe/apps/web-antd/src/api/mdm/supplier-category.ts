// 供应商分类（md_supplier_category）模块接口
// 对接 mdm-server /supplier-category/**（网关前缀 /mdm，服务内路径 /supplier-category/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：树形基础数据，parentId 指向上级（根节点为空），idPath 由后端维护；
// 上级分类创建后不可修改（编辑态禁用且不提交）；被启用供应商引用的分类禁止禁用。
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

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/mdm/supplier-category/web-options';

/** 供应商分类实体 */
export interface SupplierCategoryDTO extends BaseDTO {
  /** 分类编码（租户内唯一，新增可留空由发号器生成） */
  code?: string;
  /** 分类名称 */
  name: string;
  /** 上级分类 ID，根节点为空 */
  parentId?: number;
  /** 祖先 id 链（分号包裹、含自身，如 ;1;5;） */
  idPath?: string;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
}

/** 供应商分类树节点 */
export interface SupplierCategoryTreeNode extends SupplierCategoryDTO {
  children?: SupplierCategoryTreeNode[];
}

/** 供应商分类查询参数 */
export interface SupplierCategoryQuery {
  id?: number;
  ids?: number[];
  code?: string;
  nameLike?: string;
  parentId?: number;
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name（OR） */
  keyword?: string;
  limitSize?: number;
}

/** 供应商分类分页查询参数 */
export interface SupplierCategoryPageQuery
  extends SupplierCategoryQuery,
    PageParams {
  sort?: string[];
}

/** 供应商分类树查询参数（direction 传值时 rootId 必填） */
export interface SupplierCategoryTreeQuery extends SupplierCategoryQuery {
  rootId?: number;
  direction?: 'ASCENDANT' | 'DESCENDANTS';
}

/** 供应商分类新增/修改参数 */
export interface SupplierCategoryUpsertParams extends BaseUpsertParams {
  /** 分类编码（新增可留空由后端生成；编辑禁用） */
  code?: string;
  /** 分类名称（必填） */
  name: string;
  /** 上级分类 ID（仅新增可传，创建后不可修改） */
  parentId?: number;
  /** 显示顺序 */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
}

/** 供应商分类字典（web-options） */
async function supplierCategoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询供应商分类 */
export async function getSupplierCategoryPageApi(
  params: SupplierCategoryPageQuery,
) {
  return requestClient.post<PageResult<SupplierCategoryDTO>>(
    '/mdm/supplier-category/page',
    params,
  );
}

/** 供应商分类列表 */
export async function getSupplierCategoryListApi(
  params?: SupplierCategoryQuery,
) {
  return requestClient.post<SupplierCategoryDTO[]>(
    '/mdm/supplier-category/list',
    params ?? {},
  );
}

/** 供应商分类树（不传 direction 返回全量森林） */
export async function getSupplierCategoryTreeApi(
  params?: SupplierCategoryTreeQuery,
) {
  return requestClient.post<SupplierCategoryTreeNode[]>(
    '/mdm/supplier-category/tree',
    params ?? {},
  );
}

/** 供应商分类详情 */
export async function getSupplierCategoryDetailApi(
  id: number,
  params?: SupplierCategoryQuery,
) {
  return requestClient.post<SupplierCategoryDTO>(
    '/mdm/supplier-category/detail',
    { id, ...params },
  );
}

/** 新增/修改供应商分类 */
export async function upsertSupplierCategoryApi(
  params: SupplierCategoryUpsertParams,
) {
  return requestClient.post<{ category: SupplierCategoryDTO }>(
    '/mdm/supplier-category/upsert',
    params,
  );
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getSupplierCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, supplierCategoryWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
