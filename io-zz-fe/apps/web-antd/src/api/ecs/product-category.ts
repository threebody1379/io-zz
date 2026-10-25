// 商品分类模块接口（归属商品域）
// 对接 ecs-server /ecs/product-category/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）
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
const OPTIONS_PATH = '/ecs/product-category/web-options';

/** 商品分类实体 */
export interface ProductCategoryDTO extends BaseDTO {
  /** 分类名称 */
  name: string;
  /** 父级ID（0 表示顶级分类） */
  parentId?: number;
  /** 祖先链（含自身），分号包裹格式：;1;2; */
  idPath?: string;
  /** 排序（数值越小越靠前） */
  sort?: number;
  /** 优先级（数值越大展示越靠前） */
  priority?: number;
  /** 分类图标 */
  icon?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品分类分页查询参数 */
export interface ProductCategoryPageQuery extends PageParams {
  /** 分类名称（模糊匹配） */
  name?: string;
  /** 父级ID */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品分类新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface ProductCategoryUpsertParams extends BaseUpsertParams {
  name: string;
  parentId?: number;
  idPath?: string;
  sort?: number;
  priority?: number;
  icon?: string;
  status: EnableStatus;
}

/** 商品分类字典（web-options） */
async function productCategoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getProductCategoryPageApi(params: ProductCategoryPageQuery) {
  return requestClient.post<PageResult<ProductCategoryDTO>>('/ecs/product-category/page', params);
}

/** 详情 */
export async function getProductCategoryDetailApi(id: number) {
  return requestClient.post<ProductCategoryDTO>('/ecs/product-category/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertProductCategoryApi(params: ProductCategoryUpsertParams) {
  return requestClient.post<{ productCategory: ProductCategoryDTO }>('/ecs/product-category/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getProductCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, productCategoryWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 特性位下拉选项 */
export function getProductCategoryFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, productCategoryWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
