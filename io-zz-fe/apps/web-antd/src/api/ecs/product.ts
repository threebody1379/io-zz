// 商品（SPU）模块接口
// 对接 ecs-server /ecs/product/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；子表 product_item 全量覆盖
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';
import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/product/web-options';

/** 商品 SKU（子表） */
export interface ProductItemDTO extends BaseDTO {
  /** 所属商品ID */
  productId?: number;
  /** SKU 编码 */
  skuCode?: string;
  /** 规格描述（如 颜色:红;尺寸:L） */
  spec?: string;
  /** SKU 价格 */
  price?: number;
  /** 库存 */
  stock?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品（SPU）实体 */
export interface ProductDTO extends BaseDTO {
  /** 商品名称 */
  name: string;
  /** 所属分类ID */
  categoryId?: number;
  /** 货号（商家自定义编码） */
  code?: string;
  /** 售价 */
  price?: number;
  /** 封面图 URL */
  cover?: string;
  /** 商品描述 */
  description?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** SKU 子表 */
  items?: ProductItemDTO[];
}

/** 商品分页查询参数 */
export interface ProductPageQuery extends PageParams {
  /** 商品名称（模糊匹配） */
  name?: string;
  /** 所属分类ID */
  categoryId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否返回 SKU 子表 */
  needItems?: boolean;
}

/** 商品新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface ProductUpsertParams extends BaseUpsertParams {
  name: string;
  categoryId?: number;
  code?: string;
  price?: number;
  cover?: string;
  description?: string;
  status: EnableStatus;
  /** SKU 子表（全量覆盖） */
  items?: ProductItemDTO[];
}

/** 商品字典（web-options） */
async function productWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getProductPageApi(params: ProductPageQuery) {
  return requestClient.post<PageResult<ProductDTO>>('/ecs/product/page', params);
}

/** 详情 */
export async function getProductDetailApi(id: number) {
  return requestClient.post<ProductDTO>('/ecs/product/detail', { id, needItems: true });
}

/** 新增/修改（幂等 upsert） */
export async function upsertProductApi(params: ProductUpsertParams) {
  return requestClient.post<{ product: ProductDTO }>('/ecs/product/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getProductStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, productWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 特性位下拉选项 */
export function getProductFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, productWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
