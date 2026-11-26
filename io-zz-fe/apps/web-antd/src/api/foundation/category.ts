// MDM 通用分类（md_category）模块接口
// 对接 mdm-server /category/**（网关前缀 /mdm）；物料 / SKU / 供应商 / 客户 / 店铺 / 岗位共用一套接口，由 type 区分
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入
// 关键语义：树形基础数据，parentId 指向上级（根节点为空），idPath 由后端维护；
// 上级分类创建后不可修改；分类只做分类管理，不绑定扩展属性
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

const OPTIONS_PATH = '/mdm/category/web-options';
const BASE_PATH = '/mdm/category';

/** 分类域：物料 / SKU / 供应商 / 客户 / 店铺 / 岗位 */
export type CategoryType = 'CUSTOMER' | 'MATERIAL' | 'POST' | 'STORE' | 'SKU' | 'SUPPLIER';

export interface CategoryDTO extends BaseDTO {
  code?: string;
  name: string;
  /** 分类域（创建后不可改） */
  type?: CategoryType;
  parentId?: number;
  idPath?: string;
  priority?: number;
  status?: EnableStatus;
}

export interface CategoryTreeNode extends CategoryDTO {
  children?: CategoryTreeNode[];
}

export interface CategoryQuery {
  /** 通用接口必传：MATERIAL / SUPPLIER */
  type?: CategoryType;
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

export interface CategoryPageQuery extends CategoryQuery, PageParams {
  sort?: string[];
}

export interface CategoryTreeQuery extends CategoryQuery {
  rootId?: number;
  direction?: 'ASCENDANT' | 'DESCENDANTS';
}

export interface CategoryUpsertParams extends BaseUpsertParams {
  /** 通用接口必传：MATERIAL / SUPPLIER */
  type: CategoryType;
  code?: string;
  name: string;
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
}

async function categoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

export async function getCategoryPageApi(params: CategoryPageQuery) {
  return requestClient.post<PageResult<CategoryDTO>>(`${BASE_PATH}/page`, params);
}

export async function getCategoryListApi(params?: CategoryQuery) {
  return requestClient.post<CategoryDTO[]>(`${BASE_PATH}/list`, params ?? {});
}

export async function getCategoryTreeApi(params?: CategoryTreeQuery) {
  return requestClient.post<CategoryTreeNode[]>(`${BASE_PATH}/tree`, params ?? {});
}

export async function getCategoryDetailApi(id: number, params?: CategoryQuery) {
  return requestClient.post<CategoryDTO>(`${BASE_PATH}/detail`, { id, ...params });
}

export async function upsertCategoryApi(params: CategoryUpsertParams) {
  return requestClient.post<{ category: CategoryDTO }>(`${BASE_PATH}/upsert`, params);
}

export function getCategoryTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, categoryWebOptionsApi)
    .then((groups) => groups.types?.length ? groups.types : [
      { code: 'MATERIAL', name: '物料分类' },
      { code: 'SKU', name: 'SKU分类' },
      { code: 'SUPPLIER', name: '供应商分类' },
      { code: 'CUSTOMER', name: '客户分类' },
      { code: 'STORE', name: '店铺分类' },
      { code: 'POST', name: '岗位分类' },
    ])
    .catch(() => [
      { code: 'MATERIAL', name: '物料分类' },
      { code: 'SKU', name: 'SKU分类' },
      { code: 'SUPPLIER', name: '供应商分类' },
      { code: 'CUSTOMER', name: '客户分类' },
      { code: 'STORE', name: '店铺分类' },
      { code: 'POST', name: '岗位分类' },
    ]);
}

export function getCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, categoryWebOptionsApi)
    .then((groups) => groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS)
    .catch(() => ENABLE_STATUS_OPTIONS);
}

// 旧名称兼容层：物料 / 供应商页面保留各自入口，底层统一走 /category
export type MaterialCategoryDTO = CategoryDTO;
export type MaterialCategoryTreeNode = CategoryTreeNode;
export type MaterialCategoryQuery = CategoryQuery;
export type MaterialCategoryPageQuery = CategoryPageQuery;
export type MaterialCategoryTreeQuery = CategoryTreeQuery;
export type MaterialCategoryUpsertParams = Omit<CategoryUpsertParams, 'type'> & { type?: CategoryType };
// SKU 页面入口：底层统一走 /category，由 type = SKU 区分
export type SkuCategoryDTO = CategoryDTO;
export type SkuCategoryTreeNode = CategoryTreeNode;
export type SkuCategoryQuery = CategoryQuery;
export type SkuCategoryTreeQuery = CategoryTreeQuery;
export type SkuCategoryUpsertParams = Omit<CategoryUpsertParams, 'type'> & { type?: CategoryType };

export const getSkuCategoryPageApi = (params: SkuCategoryQuery & PageParams) =>
  getCategoryPageApi({ ...params, type: 'SKU' });
export const getSkuCategoryListApi = (params?: SkuCategoryQuery) =>
  getCategoryListApi({ ...params, type: 'SKU' });
export const getSkuCategoryTreeApi = (params?: SkuCategoryTreeQuery) =>
  getCategoryTreeApi({ ...params, type: 'SKU' });
export const getSkuCategoryDetailApi = (id: number, params?: SkuCategoryQuery) =>
  getCategoryDetailApi(id, { ...params, type: 'SKU' });
export const upsertSkuCategoryApi = (params: SkuCategoryUpsertParams) =>
  upsertCategoryApi({ ...params, type: 'SKU' });
export const getSkuCategoryStatusOptions = getCategoryStatusOptions;

export type SupplierCategoryDTO = CategoryDTO;
export type SupplierCategoryTreeNode = CategoryTreeNode;
export type SupplierCategoryQuery = CategoryQuery;
export type SupplierCategoryPageQuery = CategoryPageQuery;
export type SupplierCategoryTreeQuery = CategoryTreeQuery;
export type SupplierCategoryUpsertParams = Omit<CategoryUpsertParams, 'type'> & { type?: CategoryType };

export const getMaterialCategoryPageApi = (params: MaterialCategoryPageQuery) =>
  getCategoryPageApi({ ...params, type: 'MATERIAL' });
export const getMaterialCategoryListApi = (params?: MaterialCategoryQuery) =>
  getCategoryListApi({ ...params, type: 'MATERIAL' });
export const getMaterialCategoryTreeApi = (params?: MaterialCategoryTreeQuery) =>
  getCategoryTreeApi({ ...params, type: 'MATERIAL' });
export const getMaterialCategoryDetailApi = (id: number, params?: MaterialCategoryQuery) =>
  getCategoryDetailApi(id, { ...params, type: 'MATERIAL' });
export const upsertMaterialCategoryApi = (params: MaterialCategoryUpsertParams) =>
  upsertCategoryApi({ ...params, type: 'MATERIAL' });
export const getMaterialCategoryStatusOptions = getCategoryStatusOptions;

export const getSupplierCategoryPageApi = (params: SupplierCategoryPageQuery) =>
  getCategoryPageApi({ ...params, type: 'SUPPLIER' });
export const getSupplierCategoryListApi = (params?: SupplierCategoryQuery) =>
  getCategoryListApi({ ...params, type: 'SUPPLIER' });
export const getSupplierCategoryTreeApi = (params?: SupplierCategoryTreeQuery) =>
  getCategoryTreeApi({ ...params, type: 'SUPPLIER' });
export const getSupplierCategoryDetailApi = (id: number, params?: SupplierCategoryQuery) =>
  getCategoryDetailApi(id, { ...params, type: 'SUPPLIER' });
export const upsertSupplierCategoryApi = (params: SupplierCategoryUpsertParams) =>
  upsertCategoryApi({ ...params, type: 'SUPPLIER' });
export const getSupplierCategoryStatusOptions = getCategoryStatusOptions;

// 客户页面入口：底层统一走 /category，由 type = CUSTOMER 区分
export type CustomerCategoryDTO = CategoryDTO;
export type CustomerCategoryTreeNode = CategoryTreeNode;
export type CustomerCategoryQuery = CategoryQuery;
export type CustomerCategoryPageQuery = CategoryPageQuery;
export type CustomerCategoryTreeQuery = CategoryTreeQuery;
export type CustomerCategoryUpsertParams = Omit<CategoryUpsertParams, 'type'> & { type?: CategoryType };

export const getCustomerCategoryPageApi = (params: CustomerCategoryPageQuery) =>
  getCategoryPageApi({ ...params, type: 'CUSTOMER' });
export const getCustomerCategoryListApi = (params?: CustomerCategoryQuery) =>
  getCategoryListApi({ ...params, type: 'CUSTOMER' });
export const getCustomerCategoryTreeApi = (params?: CustomerCategoryTreeQuery) =>
  getCategoryTreeApi({ ...params, type: 'CUSTOMER' });
export const getCustomerCategoryDetailApi = (id: number, params?: CustomerCategoryQuery) =>
  getCategoryDetailApi(id, { ...params, type: 'CUSTOMER' });
export const upsertCustomerCategoryApi = (params: CustomerCategoryUpsertParams) =>
  upsertCategoryApi({ ...params, type: 'CUSTOMER' });
export const getCustomerCategoryStatusOptions = getCategoryStatusOptions;

// 店铺页面入口：底层统一走 /category，由 type = STORE 区分
export type StoreCategoryDTO = CategoryDTO;
export type StoreCategoryTreeNode = CategoryTreeNode;
export type StoreCategoryQuery = CategoryQuery;
export type StoreCategoryPageQuery = CategoryPageQuery;
export type StoreCategoryTreeQuery = CategoryTreeQuery;
export type StoreCategoryUpsertParams = Omit<CategoryUpsertParams, 'type'> & { type?: CategoryType };

export const getStoreCategoryPageApi = (params: StoreCategoryPageQuery) =>
  getCategoryPageApi({ ...params, type: 'STORE' });
export const getStoreCategoryListApi = (params?: StoreCategoryQuery) =>
  getCategoryListApi({ ...params, type: 'STORE' });
export const getStoreCategoryTreeApi = (params?: StoreCategoryTreeQuery) =>
  getCategoryTreeApi({ ...params, type: 'STORE' });
export const getStoreCategoryDetailApi = (id: number, params?: StoreCategoryQuery) =>
  getCategoryDetailApi(id, { ...params, type: 'STORE' });
export const upsertStoreCategoryApi = (params: StoreCategoryUpsertParams) =>
  upsertCategoryApi({ ...params, type: 'STORE' });
export const getStoreCategoryStatusOptions = getCategoryStatusOptions;
