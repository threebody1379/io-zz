/**
 * 盘点单（wms_stock_check + wms_stock_check_item）模块接口，对接 wms-server /wms/stock-check/**。
 * 约定：POST + JSON body；审计字段由后端登录上下文注入，前端不传。
 * 模型：账面数量从 LPN 实时查询，不落快照；实盘 / 复盘只写作业结果，差异确认才生成 ADJUST 流水。
 * 动作：generate 生成明细 / count 录实盘 / recount 复盘 / confirm 差异确认 / complete 完成 / cancel 取消；
 * 所有动作均需回传盘点单 version 做 CAS，明细录入还需回传明细行 version。
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type {
  WmsStockCheckScopeType,
  WmsStockCheckStatus,
  WmsStockCheckType,
} from './enums';
import type { WmsCoreStockRecordDTO } from './stock-record';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_STOCK_CHECK_SCOPE_TYPE_OPTIONS,
  WMS_STOCK_CHECK_STATUS_OPTIONS,
  WMS_STOCK_CHECK_TYPE_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/stock-check/web-options';

/** 盘点明细：只存实盘 / 复盘作业结果，不存账面快照 */
export interface WmsStockCheckItemDTO extends BaseDTO {
  /** 所属盘点单 ID */
  checkId?: number;
  /** 行号（单据内唯一） */
  lineNo?: number;
  /** 盘点库位 ID */
  locationId?: number;
  /** 库位编码（写入时快照） */
  locationCode?: string;
  /** LPN ID */
  lpnId?: number;
  /** LPN 编码（写入时快照） */
  lpnCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU 编码（写入时快照） */
  skuCode?: string;
  /** SKU 名称（写入时快照） */
  skuName?: string;
  /** 实盘数量 */
  actualQty?: number;
  /** 复盘数量 */
  recheckQty?: number;
  /** 备注 */
  remark?: string;
  /** 明细行版本号（录入 / 复盘 CAS） */
  version?: number;
}

/** 盘点单；detail 接口按开关装配明细与 ADJUST 流水 */
export interface WmsStockCheckDTO extends BaseDTO {
  /** 盘点单号（发号器生成，创建后不可变） */
  code?: string;
  /** 盘点类型 */
  checkType?: WmsStockCheckType;
  /** 盘点范围类型 */
  scopeType?: WmsStockCheckScopeType;
  /** 盘点范围 ID：全仓时为空 */
  scopeId?: number;
  /** 盘点仓库 ID */
  warehouseId?: number;
  /** 仓库名称（写入时快照） */
  warehouseName?: string;
  /** 单据状态 */
  status?: WmsStockCheckStatus;
  /** 是否已进入复盘（最终实盘口径以复盘值为准） */
  recheckFlag?: boolean;
  /** 备注 */
  remark?: string;
  /** 单据版本号（所有动作 CAS） */
  version?: number;
  items?: WmsStockCheckItemDTO[];
  stockRecords?: WmsCoreStockRecordDTO[];
}

/** 盘点单分页查询参数 */
export interface WmsStockCheckQuery extends PageParams {
  code?: string;
  checkType?: WmsStockCheckType;
  scopeType?: WmsStockCheckScopeType;
  scopeId?: number;
  warehouseId?: number;
  status?: WmsStockCheckStatus;
  recheckFlag?: boolean;
  sort?: string[];
}

/** 盘点单新增 / 修改参数（仅 CREATED 可编辑，更新必须回传 version） */
export interface WmsStockCheckUpsertParams extends BaseUpsertParams {
  checkType?: WmsStockCheckType;
  scopeType?: WmsStockCheckScopeType;
  /** 全仓时不传；按库区 / 库位时必填 */
  scopeId?: number;
  warehouseId?: number;
  remark?: string;
  version?: number;
  /** 仅支持 scopeId / remark */
  updateNullFields?: string[];
  /** 手工维护明细（不传表示不改，一般走 generate 动作自动生成） */
  items?: WmsStockCheckItemDTO[];
  removedItemIds?: number[];
}

/** 实时差异行：bookQty / diffQty 均为派生值，不落库 */
export interface WmsStockCheckItemDiffDTO {
  checkId?: number;
  itemId?: number;
  lineNo?: number;
  locationId?: number;
  locationCode?: string;
  lpnId?: number;
  lpnCode?: string;
  skuId?: number;
  skuCode?: string;
  skuName?: string;
  /** 账面数量：LPN.totalQty 实时值 */
  bookQty?: number;
  actualQty?: number;
  recheckQty?: number;
  /** 最终实盘数量：有复盘取复盘值，否则取实盘值 */
  physicalQty?: number;
  /** 差异 = 最终实盘 - 账面，正数盘盈、负数盘亏 */
  diffQty?: number;
  /** 调账时用于 LPN CAS */
  lpnVersion?: number;
}

/** 录入实盘 / 复盘行：version 为明细行当前版本 */
export interface WmsStockCheckQtyRow {
  itemId: number;
  version?: number;
  qty: number;
  remark?: string;
}

/** 差异确认行：可选，用于锁定 LPN 期望版本；不传则使用确认时读到的版本 */
export interface WmsStockCheckConfirmRow {
  itemId: number;
  lpnVersion?: number;
}

/** 盘点动作通用入参：各动作只消费自己需要的字段 */
export interface WmsStockCheckActionParams {
  checkId: number;
  version: number;
  items?: WmsStockCheckConfirmRow[] | WmsStockCheckQtyRow[];
  reason?: string;
  remark?: string;
}

/** 盘点动作统一出参 */
export interface WmsStockCheckActionResult {
  check?: WmsStockCheckDTO;
  diffs?: WmsStockCheckItemDiffDTO[];
  changes?: WmsCoreStockRecordDTO[];
}

/** 分页查询盘点单 */
export async function getWmsStockCheckPageApi(params: WmsStockCheckQuery) {
  return requestClient.post<PageResult<WmsStockCheckDTO>>(
    '/wms/stock-check/page',
    params,
  );
}

/** 盘点单列表（用于下拉等，默认最多 200 条） */
export async function getWmsStockCheckListApi(params?: WmsStockCheckQuery) {
  return requestClient.post<WmsStockCheckDTO[]>(
    '/wms/stock-check/list',
    params ?? {},
  );
}

/** 盘点单详情（装配明细与差异调整流水） */
export async function getWmsStockCheckDetailApi(id: number) {
  return requestClient.post<WmsStockCheckDTO>('/wms/stock-check/detail', {
    id,
  });
}

/** 实时差异：账面取 LPN.totalQty，最终实盘取复盘值（无复盘取实盘值） */
export async function getWmsStockCheckDiffApi(id: number) {
  return requestClient.post<WmsStockCheckItemDiffDTO[]>(
    '/wms/stock-check/diff',
    { id },
  );
}

/** 新增 / 修改盘点单 */
export async function upsertWmsStockCheckApi(
  params: WmsStockCheckUpsertParams,
) {
  return requestClient.post<{ check: WmsStockCheckDTO }>(
    '/wms/stock-check/upsert',
    params,
  );
}

/** 生成盘点明细（仅动态盘点、CREATED 状态） */
export async function generateWmsStockCheckApi(
  params: WmsStockCheckActionParams,
) {
  return requestClient.post<WmsStockCheckActionResult>(
    '/wms/stock-check/generate',
    params,
  );
}

/** 录入实盘数量（只改作业结果，不改库存） */
export async function countWmsStockCheckApi(params: WmsStockCheckActionParams) {
  return requestClient.post<WmsStockCheckActionResult>(
    '/wms/stock-check/count',
    params,
  );
}

/** 复盘：动态盘点存在差异时确认前必须执行 */
export async function recountWmsStockCheckApi(
  params: WmsStockCheckActionParams,
) {
  return requestClient.post<WmsStockCheckActionResult>(
    '/wms/stock-check/recount',
    params,
  );
}

/** 差异确认：按实时账面差额生成 ADJUST 流水 */
export async function confirmWmsStockCheckApi(
  params: WmsStockCheckActionParams,
) {
  return requestClient.post<WmsStockCheckActionResult>(
    '/wms/stock-check/confirm',
    params,
  );
}

/** 完成盘点（仅 CONFIRMED 状态） */
export async function completeWmsStockCheckApi(
  params: WmsStockCheckActionParams,
) {
  return requestClient.post<WmsStockCheckActionResult>(
    '/wms/stock-check/complete',
    params,
  );
}

/** 取消未确认的盘点单 */
export async function cancelWmsStockCheckApi(
  params: WmsStockCheckActionParams,
) {
  return requestClient.post<WmsStockCheckActionResult>(
    '/wms/stock-check/cancel',
    params,
  );
}

async function stockCheckWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

function optionGetter(
  key: keyof WebOptionGroup,
  fallback: WebOption[],
): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, stockCheckWebOptionsApi)
    .then((groups) => (groups[key]?.length ? groups[key] : fallback))
    .catch(() => fallback);
}

/** 盘点类型下拉选项 */
export function getWmsStockCheckTypeOptions(): Promise<WebOption[]> {
  return optionGetter('checkTypes', WMS_STOCK_CHECK_TYPE_OPTIONS);
}

/** 盘点范围类型下拉选项 */
export function getWmsStockCheckScopeTypeOptions(): Promise<WebOption[]> {
  return optionGetter('scopeTypes', WMS_STOCK_CHECK_SCOPE_TYPE_OPTIONS);
}

/** 盘点单状态下拉选项 */
export function getWmsStockCheckStatusOptions(): Promise<WebOption[]> {
  return optionGetter('statuses', WMS_STOCK_CHECK_STATUS_OPTIONS);
}
