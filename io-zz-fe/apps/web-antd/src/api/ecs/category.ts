// 商品分类模块接口
// 对接 ecs-server /ecs/category/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）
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
const OPTIONS_PATH = '/ecs/category/web-options';

/** 商品分类实体 */
export interface CategoryDTO extends BaseDTO {
  /** 分类名称 */
  name: string;
  /** 父级ID（0 表示顶级分类） */
  parentId?: number;
  /** 祖先链（含自身），分号包裹格式：;1;2; */
  idPath?: string;
  /** 排序（数值越小越靠前） */
  sort?: number;
  /** 分类图标 */
  icon?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品分类分页查询参数 */
export interface CategoryPageQuery extends PageParams {
  /** 分类名称（模糊匹配） */
  name?: string;
  /** 父级ID */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 商品分类新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface CategoryUpsertParams extends BaseUpsertParams {
  name: string;
  parentId?: number;
  idPath?: string;
  sort?: number;
  icon?: string;
  status: EnableStatus;
}

/** 商品分类字典（web-options） */
async function categoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getCategoryPageApi(params: CategoryPageQuery) {
  return requestClient.post<PageResult<CategoryDTO>>('/ecs/category/page', params);
}

/** 详情 */
export async function getCategoryDetailApi(id: number) {
  return requestClient.post<CategoryDTO>('/ecs/category/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertCategoryApi(params: CategoryUpsertParams) {
  return requestClient.post<{ category: CategoryDTO }>('/ecs/category/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, categoryWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 特性位下拉选项 */
export function getCategoryFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, categoryWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
