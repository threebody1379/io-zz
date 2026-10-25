// 商品 SKU 模块接口（独立维护，库存由 WMS 负责）
// 对接 ecs-server /ecs/product-sku/**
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
const OPTIONS_PATH = '/ecs/product-sku/web-options';

/** SKU 类型：PHYSICAL-实物 / VIRTUAL-虚拟 */
export type SkuType = 'PHYSICAL' | 'VIRTUAL';

/** 商品 SKU 实体 */
export interface ProductSkuDTO extends BaseDTO {
  /** SKU 编码 */
  skuCode?: string;
  /** SKU 名称 */
  skuName?: string;
  /** 类型（SkuType） */
  type?: SkuType;
  /** SKU 价格 */
  price?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品 SKU 分页查询参数 */
export interface ProductSkuPageQuery extends PageParams {
  /** SKU 编码 */
  skuCode?: string;
  /** SKU 名称（模糊匹配） */
  skuName?: string;
  /** 类型（SkuType） */
  type?: SkuType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品 SKU 新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface ProductSkuUpsertParams extends BaseUpsertParams {
  skuCode: string;
  skuName?: string;
  type?: SkuType;
  price?: number;
  status: EnableStatus;
}

/** 商品 SKU 字典（web-options） */
async function productSkuWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getProductSkuPageApi(params: ProductSkuPageQuery) {
  return requestClient.post<PageResult<ProductSkuDTO>>('/ecs/product-sku/page', params);
}

/** 详情 */
export async function getProductSkuDetailApi(id: number) {
  return requestClient.post<ProductSkuDTO>('/ecs/product-sku/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertProductSkuApi(params: ProductSkuUpsertParams) {
  return requestClient.post<{ productSku: ProductSkuDTO }>('/ecs/product-sku/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getProductSkuStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, productSkuWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 类型下拉选项 */
export function getProductSkuTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, productSkuWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}
