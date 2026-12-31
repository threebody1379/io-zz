// 行政区划（md_region）模块接口
// 对接 mdm-server /region/**（网关前缀 /mdm，服务内路径 /region/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 按租户隔离（tenant_id 由后端从登录上下文注入），租户可在自己的区划树下自行添加镇/街道；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入），code 创建后不可修改。
import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/**
 * 行政区划（Region）模块接口
 * @description 对接 mdm-server /region/**（主数据域，代理前缀 /api/mdm，本文件请求路径以 /mdm 开头）：
 * - 查询/保存接口以 POST + JSON body 提交
 * - 行政区划为树形结构（parentId 关联同租户上级，level 表示层级），提供 /region/tree 树形查询
 * - code 为租户内业务身份，创建后不可修改；业务表冗余存的 *_code 即此处 code
 * - 变更不发领域事件，启停状态由管理端显式维护
 */
export type RegionStatus = EnableStatus;

/** 行政区划实体/DTO */
export interface RegionDTO extends BaseDTO {
  /** 区域编码（租户内唯一，创建后不可修改） */
  code?: string;
  /** 区域名称 */
  name?: string;
  /** 父级 ID（顶级为 0） */
  parentId?: number;
  /** 层级（0 国家 / 1 省 / 2 市 / 3 县 / 4 乡镇） */
  level?: number;
  /** 经度 */
  lng?: string;
  /** 纬度 */
  lat?: string;
  /** 地理哈希（由后端按经纬度计算） */
  geoHash?: string;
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
  /** 区域编码：新增必填且租户内唯一；修改时须与原值一致 */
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
const REGION_OPTIONS_PATH = '/mdm/region/web-options';

/** 行政区划字典（web-options） */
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
  return requestClient.post<PageResult<RegionDTO>>('/mdm/region/page', params);
}

/** 行政区划列表查询（POST /region/list） */
export async function getRegionListApi(params?: Record<string, unknown>) {
  return requestClient.post<RegionDTO[]>('/mdm/region/list', params ?? {});
}

/** 行政区划树形查询（POST /region/tree） */
export async function getRegionTreeApi(params?: Record<string, unknown>) {
  return requestClient.post<RegionTreeNodeDTO[]>('/mdm/region/tree', params ?? {});
}

/** 行政区划详情（POST /region/detail） */
export async function getRegionDetailApi(id: number) {
  return requestClient.post<RegionDTO>('/mdm/region/detail', { id });
}

/** 行政区划新增/修改（POST /region/upsert） */
export async function upsertRegionApi(params: RegionUpsertParams) {
  return requestClient.post<RegionDTO>('/mdm/region/upsert', params);
}
