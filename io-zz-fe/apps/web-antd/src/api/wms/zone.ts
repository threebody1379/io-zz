/**
 * 库区主档（wms_zone）模块接口，对接 wms-server /wms/zone/**。
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/zone/web-options';

/** 库区主档 */
export interface WmsCoreZoneDTO extends BaseDTO {
  /** 库区编码（仓库内唯一，创建后不可修改） */
  code?: string;
  /** 库区名称 */
  name?: string;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 所属仓库 ID（创建后不可修改） */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
  /** 乐观锁版本（更新必传） */
  version?: number;
}

/** 库区分页查询参数 */
export interface WmsCoreZoneQuery extends PageParams {
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 编码（精确匹配） */
  code?: string;
  /** 名称（精确匹配） */
  name?: string;
  /** 名称（模糊匹配） */
  nameLike?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 所属仓库 ID */
  warehouseId?: number;
}

/** 库区新增/修改参数 */
export interface WmsCoreZoneUpsertParams extends BaseUpsertParams {
  code?: string;
  name: string;
  remark?: string;
  status?: EnableStatus;
  warehouseId: number;
  version?: number;
  /** 显式置空字段，仅支持 remark */
  updateNullFields?: string[];
}

/** 分页查询库区 */
export async function getWmsCoreZonePageApi(params: WmsCoreZoneQuery) {
  return requestClient.post<PageResult<WmsCoreZoneDTO>>(
    '/wms/zone/page',
    params,
  );
}

/** 库区详情（id 必填） */
export async function getWmsCoreZoneDetailApi(id: number) {
  return requestClient.post<WmsCoreZoneDTO>('/wms/zone/detail', { id });
}

/** 库区列表（用于下拉等，默认最多 200 条） */
export async function getWmsCoreZoneListApi(params?: WmsCoreZoneQuery) {
  return requestClient.post<WmsCoreZoneDTO[]>('/wms/zone/list', params ?? {});
}

/** 新增/修改库区 */
export async function upsertWmsCoreZoneApi(params: WmsCoreZoneUpsertParams) {
  return requestClient.post<{ zone: WmsCoreZoneDTO }>(
    '/wms/zone/upsert',
    params,
  );
}

async function zoneWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 库区状态下拉选项（web-options 仅返回 statuses） */
export function getWmsCoreZoneStatusOptions(): Promise<
  typeof ENABLE_STATUS_OPTIONS
> {
  return cachedWebOptions(OPTIONS_PATH, zoneWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
