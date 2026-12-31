// 商品属性（goods_attr）模块接口
// 对接 ecs-server /ecs/goods/attr/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

/** 选项直接复用公共 WebOption（code + name），与后端 Attr.options 一致 */

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/goods/attr/web-options';

/** 录入方式（与后端 AttrTypeEnum 对应） */
export type GoodsAttrType = 'INPUT' | 'SELECT' | 'MULTI_SELECT';

/** 适用范围（与后端 AttrScopeEnum 对应，可多选） */
export type GoodsAttrScope = 'CATEGORY' | 'SPU' | 'SKU';

/**
 * 商品属性实体
 * @description 平级基础数据：type 决定录入方式，options 存 SELECT/MULTI_SELECT 的选项（复用 WebOption），
 * scopes 表示该属性可挂载到的对象（分类 / SPU / SKU，可多选）
 */
export interface GoodsAttrDTO extends BaseDTO {
  /** 属性编码（全局唯一，新增可留空由后端生成） */
  code?: string;
  /** 属性名称（如 颜色、尺寸） */
  name: string;
  /** 录入方式（AttrTypeEnum） */
  type?: GoodsAttrType;
  /** 选项（type 为 SELECT/MULTI_SELECT 时生效，复用公共 WebOption：code 存储值 / name 展示名） */
  options?: WebOption[];
  /** 适用范围（可多选：CATEGORY / SPU / SKU） */
  scopes?: GoodsAttrScope[];
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 属性查询参数（后端 ListReq） */
export interface GoodsAttrQuery {
  /** 属性 ID */
  id?: number;
  /** 属性编码（精确匹配） */
  code?: string;
  /** 属性名称（模糊匹配） */
  name?: string;
  /** 录入方式（精确匹配） */
  type?: GoodsAttrType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 查询行数上限 */
  limitSize?: number;
}

/** 属性分页查询参数 */
export interface GoodsAttrPageQuery extends PageParams {
  /** 属性编码（精确匹配） */
  code?: string;
  /** 属性名称（模糊匹配） */
  name?: string;
  /** 录入方式（精确匹配） */
  type?: GoodsAttrType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 属性新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * code 新增可留空由后端生成；type 为 SELECT/MULTI_SELECT 时 options 必填。
 */
export interface GoodsAttrUpsertParams extends BaseUpsertParams {
  /** 属性编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 属性名称（必填） */
  name: string;
  /** 录入方式（INPUT / SELECT / MULTI_SELECT） */
  type?: GoodsAttrType;
  /** 选项（type 为 SELECT/MULTI_SELECT 时生效，复用公共 WebOption：code 存储值 / name 展示名） */
  options?: WebOption[];
  /** 适用范围（可多选：CATEGORY / SPU / SKU） */
  scopes?: GoodsAttrScope[];
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 属性字典（web-options） */
async function goodsAttrWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询属性 */
export async function getGoodsAttrPageApi(params: GoodsAttrPageQuery) {
  return requestClient.post<PageResult<GoodsAttrDTO>>('/ecs/goods/attr/page', params);
}

/** 属性详情 */
export async function getGoodsAttrDetailApi(id: number) {
  return requestClient.post<GoodsAttrDTO>('/ecs/goods/attr/detail', { id });
}

/** 属性列表（用于按 scope 筛选、下拉选项等） */
export async function getGoodsAttrListApi(params?: GoodsAttrQuery) {
  return requestClient.post<GoodsAttrDTO[]>('/ecs/goods/attr/list', params ?? {});
}

/** 新增/修改属性（幂等 upsert） */
export async function upsertGoodsAttrApi(params: GoodsAttrUpsertParams) {
  return requestClient.post<{ attr: GoodsAttrDTO }>('/ecs/goods/attr/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getGoodsAttrStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsAttrWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 录入方式下拉选项（web-options 缓存） */
export function getGoodsAttrTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsAttrWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 适用范围下拉选项（web-options 缓存，可多选） */
export function getGoodsAttrScopeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsAttrWebOptionsApi)
    .then((groups) => groups.scopes ?? [])
    .catch(() => []);
}
