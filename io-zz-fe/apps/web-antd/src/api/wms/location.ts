/**
 * 库位主档（wms_location）模块接口，对接 wms-server /wms/location/**。
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import type { WmsCoreLocationType } from './enums';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';
import { WMS_CORE_LOCATION_TYPE_OPTIONS } from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/location/web-options';

/** 库位主档 */
export interface WmsCoreLocationDTO extends BaseDTO {
  /** 巷道 */
  aisle?: string;
  /** 件数容量上限（null/0 表示不限） */
  capacityQty?: number;
  /** 容积上限 cm³ */
  capacityVolume?: number;
  /** 承重上限 kg */
  capacityWeight?: number;
  /** 库位编码（仓库内唯一，创建后不可修改） */
  code?: string;
  /** 层 */
  level?: string;
  /** 库位名称 */
  name?: string;
  /** 货架 */
  rack?: string;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 库区 ID */
  zoneId?: number;
  /** 库区编码（冗余） */
  zoneCode?: string;
  /** 库区名称（冗余） */
  zoneName?: string;
  /** 库位类型 */
  type?: WmsCoreLocationType;
  /** 乐观锁版本（更新必传） */
  version?: number;
  /** 所属仓库 ID（创建后不可修改） */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
}

/** 库位分页查询参数 */
export interface WmsCoreLocationQuery extends PageParams {
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 巷道（精确匹配） */
  aisle?: string;
  /** 编码（精确匹配） */
  code?: string;
  /** 库位类型 */
  type?: WmsCoreLocationType;
  /** 名称（精确匹配） */
  name?: string;
  /** 名称（模糊匹配） */
  nameLike?: string;
  /** 货架（精确匹配） */
  rack?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 库区 ID */
  zoneId?: number;
  /** 所属仓库 ID */
  warehouseId?: number;
}

/** 库位新增/修改参数 */
export interface WmsCoreLocationUpsertParams extends BaseUpsertParams {
  aisle?: string;
  capacityQty?: number;
  capacityVolume?: number;
  capacityWeight?: number;
  code?: string;
  level?: string;
  name: string;
  rack?: string;
  remark?: string;
  status?: EnableStatus;
  type?: WmsCoreLocationType;
  warehouseId: number;
  zoneId?: number;
  version?: number;
  /** 显式置空字段：remark / zoneId / capacityQty / capacityWeight / capacityVolume */
  updateNullFields?: string[];
}

/** 分页查询库位 */
export async function getWmsCoreLocationPageApi(params: WmsCoreLocationQuery) {
  return requestClient.post<PageResult<WmsCoreLocationDTO>>(
    '/wms/location/page',
    params,
  );
}

/** 库位详情（id 必填） */
export async function getWmsCoreLocationDetailApi(id: number) {
  return requestClient.post<WmsCoreLocationDTO>('/wms/location/detail', { id });
}

/** 库位列表（用于下拉等，默认最多 200 条） */
export async function getWmsCoreLocationListApi(params?: WmsCoreLocationQuery) {
  return requestClient.post<WmsCoreLocationDTO[]>(
    '/wms/location/list',
    params ?? {},
  );
}

/** 新增/修改库位 */
export async function upsertWmsCoreLocationApi(
  params: WmsCoreLocationUpsertParams,
) {
  return requestClient.post<{ location: WmsCoreLocationDTO }>(
    '/wms/location/upsert',
    params,
  );
}

async function locationWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 库位类型下拉选项 */
export function getWmsCoreLocationTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, locationWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : WMS_CORE_LOCATION_TYPE_OPTIONS,
    )
    .catch(() => WMS_CORE_LOCATION_TYPE_OPTIONS);
}

/** 库位状态下拉选项 */
export function getWmsCoreLocationStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, locationWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
