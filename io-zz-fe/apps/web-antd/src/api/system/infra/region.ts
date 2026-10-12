import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 行政区划（Region）模块接口
 * @description 对接 infra-server /region/**（基础设施域，代理前缀 /api/infra，本文件请求路径以 /infra 开头）：
 * - 查询/保存接口以 POST + JSON body 提交
 * - 行政区划为树形结构（parentId 关联上级，level 表示层级），提供 /region/tree 树形查询
 * - 新增/编辑不传审计字段，操作人由后端从登录上下文注入
 * @note OpenAPI 文档中 /region/upsert、/region/page 复用了通用 UpsertReq/PageReq（含 type/content 等 SMS 字段），
 *   属代码生成泛型失真；Region 真实业务字段以 RegionDTO 为准
 *   （code / name / parentId / level / lng / lat / geoHash / districtCode / status）
 */

/** 行政区划状态（对应后端 EnableEnum，与 RegionDTO.status 对齐） */
export type RegionStatus = EnableStatus;

/** 行政区划实体/DTO */
export interface RegionDTO extends BaseDTO {
  /** 区域编码 */
  code?: string;
  /** 区域名称 */
  name?: string;
  /** 父级 ID（顶级为 null / 0） */
  parentId?: number;
  /** 层级（1 表示顶级，向下递增） */
  level?: number;
  /** 经度 */
  lng?: string;
  /** 纬度 */
  lat?: string;
  /** 地理哈希 */
  geoHash?: string;
  /** 行政区划编码（districtCode） */
  districtCode?: string;
  /** 启用状态（ENABLE / DISABLE） */
  status?: RegionStatus;
}

/** 行政区划树节点（含子节点，用于 tree 接口） */
export interface RegionTreeNodeDTO extends RegionDTO {
  /** 子节点 */
  children?: RegionTreeNodeDTO[];
}

/** 行政区划分页查询条件 */
export interface RegionPageQuery extends PageParams {
  /** 名称模糊匹配 */
  nameLike?: string;
  /** 区域编码（精确匹配） */
  code?: string;
  /** 状态（ENABLE / DISABLE） */
  status?: RegionStatus;
}

/** 行政区划新增/修改参数（业务字段 + 可选 id） */
export interface RegionUpsertParams {
  /** 主键 ID：修改时必传，新增不传 */
  id?: number;
  /** 区域编码 */
  code?: string;
  /** 区域名称 */
  name?: string;
  /** 父级 ID（顶级留空） */
  parentId?: number;
  /** 层级（不传由后端按父级推算） */
  level?: number;
  /** 经度 */
  lng?: string;
  /** 纬度 */
  lat?: string;
  /** 启用状态（ENABLE / DISABLE） */
  status?: RegionStatus;
}

/** web-options 缓存路径 */
const REGION_OPTIONS_PATH = '/infra/region/web-options';

/**
 * 行政区划字典（web-options）
 * @description POST /region/web-options，返回分组选项（含 status 等）；不可用时用 EnableEnum 内置字典兜底
 */
async function regionWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(REGION_OPTIONS_PATH, {});
}

/** 行政区划状态下拉选项 */
export function getRegionStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(REGION_OPTIONS_PATH, regionWebOptionsApi)
    .then((groups) =>
      groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 行政区划分页查询（POST /region/page） */
export async function getRegionPageApi(params: RegionPageQuery) {
  return requestClient.post<PageResult<RegionDTO>>('/infra/region/page', params);
}

/** 行政区划列表查询（POST /region/list） */
export async function getRegionListApi(params?: Record<string, unknown>) {
  return requestClient.post<RegionDTO[]>('/infra/region/list', params ?? {});
}

/** 行政区划树形查询（POST /region/tree） */
export async function getRegionTreeApi(params?: Record<string, unknown>) {
  return requestClient.post<RegionTreeNodeDTO[]>('/infra/region/tree', params ?? {});
}

/** 行政区划详情（POST /region/detail） */
export async function getRegionDetailApi(id: number) {
  return requestClient.post<RegionDTO>('/infra/region/detail', { id });
}

/** 行政区划新增/修改（POST /region/upsert） */
export async function upsertRegionApi(params: RegionUpsertParams) {
  return requestClient.post<RegionDTO>('/infra/region/upsert', params);
}
