// 品牌（goods_brand）模块接口
// 对接 ecs-server /ecs/goods/brand/**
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

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/goods/brand/web-options';

/**
 * 品牌实体
 * @description 平级基础数据（非树形）：code 唯一且创建后不可变，
 * firstLetter 取名称首字母大写，便于前端按字母索引检索
 */
export interface GoodsBrandDTO extends BaseDTO {
  /** 品牌编码（唯一，新增可留空由后端生成） */
  code?: string;
  /** 品牌名称 */
  name: string;
  /** 品牌Logo URL */
  logo?: string;
  /** 品牌首字母（大写 A-Z） */
  firstLetter?: string;
  /** 品牌描述 */
  description?: string;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 品牌分页查询参数 */
export interface GoodsBrandPageQuery extends PageParams {
  /** 品牌编码（精确匹配） */
  code?: string;
  /** 品牌名称（模糊匹配） */
  name?: string;
  /** 品牌首字母（精确匹配，大写 A-Z） */
  firstLetter?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 品牌新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * firstLetter 不传时后端取名称首字母大写。
 */
export interface GoodsBrandUpsertParams extends BaseUpsertParams {
  /** 品牌编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 品牌名称（必填） */
  name: string;
  /** 品牌Logo URL */
  logo?: string;
  /** 品牌首字母（不传取名称首字母大写） */
  firstLetter?: string;
  /** 品牌描述 */
  description?: string;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 品牌字典（web-options） */
async function goodsBrandWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询品牌 */
export async function getGoodsBrandPageApi(params: GoodsBrandPageQuery) {
  return requestClient.post<PageResult<GoodsBrandDTO>>('/ecs/goods/brand/page', params);
}

/** 品牌详情 */
export async function getGoodsBrandDetailApi(id: number) {
  return requestClient.post<GoodsBrandDTO>('/ecs/goods/brand/detail', { id });
}

/** 品牌列表（用于下拉选项等） */
export async function getGoodsBrandListApi(params?: GoodsBrandPageQuery) {
  return requestClient.post<GoodsBrandDTO[]>('/ecs/goods/brand/list', params ?? {});
}

/** 新增/修改品牌（幂等 upsert） */
export async function upsertGoodsBrandApi(params: GoodsBrandUpsertParams) {
  return requestClient.post<{ brand: GoodsBrandDTO }>('/ecs/goods/brand/upsert', params);
}

/** 品牌状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getGoodsBrandStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsBrandWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
