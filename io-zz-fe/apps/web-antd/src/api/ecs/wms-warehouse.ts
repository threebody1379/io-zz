// 仓库（wms_warehouse）模块接口
// 对接 ecs-server /ecs/wms/warehouse/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入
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
const OPTIONS_PATH = '/ecs/wms/warehouse/web-options';

/** 仓库类型（SELF 自有 / THIRD_PARTY 第三方 / STORE 门店仓） */
export type WmsWarehouseType = 'SELF' | 'STORE' | 'THIRD_PARTY';

/**
 * 仓库实体
 * @description 库存按仓库维度记录（wms_inventory.warehouse_id 关联本仓库），
 * code 唯一且创建后不可变；type 区分仓库类型。
 */
export interface WmsWarehouseDTO extends BaseDTO {
  /** 仓库编码（唯一，新增可留空由后端生成） */
  code?: string;
  /** 仓库名称 */
  name: string;
  /** 仓库类型 */
  type?: WmsWarehouseType;
  /** 省份 */
  province?: string;
  /** 城市 */
  city?: string;
  /** 区/县 */
  district?: string;
  /** 详细地址 */
  address?: string;
  /** 联系人 */
  contactName?: string;
  /** 联系电话 */
  contactPhone?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
}

/** 仓库分页查询参数 */
export interface WmsWarehousePageQuery extends PageParams {
  /** 仓库编码（精确匹配） */
  code?: string;
  /** 仓库名称（模糊匹配，后端映射 nameLike） */
  name?: string;
  /** 仓库类型 */
  type?: WmsWarehouseType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 查询行数上限（列表下拉用） */
  limitSize?: number;
}

/** 仓库新增/修改参数 */
export interface WmsWarehouseUpsertParams extends BaseUpsertParams {
  /** 仓库编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 仓库名称（必填） */
  name: string;
  /** 仓库类型 */
  type?: WmsWarehouseType;
  /** 省份 */
  province?: string;
  /** 城市 */
  city?: string;
  /** 区/县 */
  district?: string;
  /** 详细地址 */
  address?: string;
  /** 联系人 */
  contactName?: string;
  /** 联系电话 */
  contactPhone?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
}

/** 仓库字典（web-options） */
async function wmsWarehouseWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询仓库 */
export async function getWmsWarehousePageApi(params: WmsWarehousePageQuery) {
  return requestClient.post<PageResult<WmsWarehouseDTO>>('/ecs/wms/warehouse/page', params);
}

/** 仓库详情 */
export async function getWmsWarehouseDetailApi(id: number) {
  return requestClient.post<WmsWarehouseDTO>('/ecs/wms/warehouse/detail', { id });
}

/** 仓库列表（用于下拉选项等） */
export async function getWmsWarehouseListApi(params?: WmsWarehousePageQuery) {
  return requestClient.post<WmsWarehouseDTO[]>('/ecs/wms/warehouse/list', params ?? {});
}

/** 新增/修改仓库（幂等 upsert） */
export async function upsertWmsWarehouseApi(params: WmsWarehouseUpsertParams) {
  return requestClient.post<{ warehouse: WmsWarehouseDTO }>('/ecs/wms/warehouse/upsert', params);
}

/** 仓库类型下拉选项 */
export function getWmsWarehouseTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, wmsWarehouseWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 仓库状态下拉选项（含内置兜底） */
export function getWmsWarehouseStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, wmsWarehouseWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
