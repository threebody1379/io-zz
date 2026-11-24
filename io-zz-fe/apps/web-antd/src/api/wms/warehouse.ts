/**
 * 仓库主档（wms_warehouse）模块接口，对接 wms-server /wms/warehouse/**。
 * 约定：POST + JSON body；upsert 幂等，更新必须回传 version；审计字段由后端注入。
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

import type { WmsCoreWarehouseType } from './enums';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';
import { WMS_CORE_WAREHOUSE_TYPE_OPTIONS } from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/warehouse/web-options';

/** 仓库主档 */
export interface WmsCoreWarehouseDTO extends BaseDTO {
  /** 详细地址 */
  address?: string;
  /** 城市 */
  city?: string;
  /** 联系人（联系电话由后端掩码展示） */
  contactName?: string;
  /** 联系电话（加密存储、掩码展示） */
  contactPhone?: string;
  /** 仓库编码（租户内唯一，创建后不可修改） */
  code?: string;
  /** 区县 */
  district?: string;
  /** 仓库名称 */
  name?: string;
  /** 省份 */
  province?: string;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 仓库类型 */
  type?: WmsCoreWarehouseType;
  /** 乐观锁版本（更新必传） */
  version?: number;
}

/** 仓库分页查询参数 */
export interface WmsCoreWarehouseQuery extends PageParams {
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
  /** 仓库类型 */
  type?: WmsCoreWarehouseType;
}

/** 仓库新增/修改参数 */
export interface WmsCoreWarehouseUpsertParams extends BaseUpsertParams {
  address?: string;
  city?: string;
  code?: string;
  contactName?: string;
  contactPhone?: string;
  district?: string;
  name: string;
  province?: string;
  remark?: string;
  status?: EnableStatus;
  type?: WmsCoreWarehouseType;
  /** 更新时必传（从详情回传） */
  version?: number;
  /** 显式置空字段，仅支持 remark */
  updateNullFields?: string[];
}

/** 分页查询仓库 */
export async function getWmsCoreWarehousePageApi(
  params: WmsCoreWarehouseQuery,
) {
  return requestClient.post<PageResult<WmsCoreWarehouseDTO>>(
    '/wms/warehouse/page',
    params,
  );
}

/** 仓库详情（id 必填） */
export async function getWmsCoreWarehouseDetailApi(id: number) {
  return requestClient.post<WmsCoreWarehouseDTO>('/wms/warehouse/detail', {
    id,
  });
}

/** 仓库列表（用于下拉等，默认最多 200 条） */
export async function getWmsCoreWarehouseListApi(
  params?: WmsCoreWarehouseQuery,
) {
  return requestClient.post<WmsCoreWarehouseDTO[]>(
    '/wms/warehouse/list',
    params ?? {},
  );
}

/** 新增/修改仓库 */
export async function upsertWmsCoreWarehouseApi(
  params: WmsCoreWarehouseUpsertParams,
) {
  return requestClient.post<{ warehouse: WmsCoreWarehouseDTO }>(
    '/wms/warehouse/upsert',
    params,
  );
}

async function warehouseWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 仓库类型下拉选项 */
export function getWmsCoreWarehouseTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, warehouseWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : WMS_CORE_WAREHOUSE_TYPE_OPTIONS,
    )
    .catch(() => WMS_CORE_WAREHOUSE_TYPE_OPTIONS);
}

/** 仓库状态下拉选项 */
export function getWmsCoreWarehouseStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, warehouseWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
