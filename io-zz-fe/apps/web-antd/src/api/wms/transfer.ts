/**
 * 调拨单（wms_transfer_order + wms_transfer_item）模块接口，对接 wms-server /wms/transfer/**。
 * 约定：POST + JSON body；审计字段由后端登录上下文注入，前端不传。
 * 模型：一张单驱动调出仓扣减与调入仓在途 LPN 生成，不额外生成出 / 入库单；
 * shippedQty / receivedQty 只是作业进度，库存真源始终是 LPN 与 stock_record。
 * 动作：ship 按调出仓 LPN 发运 / transit 确认在途 / receive 在途 LPN 上架 /
 * complete 收足且无在途时完成 / cancel 仅未发运可取消；所有动作需回传单据 version 做 CAS。
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import type { WmsTransferStatus, WmsTransferType } from './enums';
import type { WmsCoreStockRecordDTO } from './stock-record';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_TRANSFER_STATUS_OPTIONS,
  WMS_TRANSFER_TYPE_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/transfer/web-options';

/** 调拨明细：计划量与发运 / 收货作业进度（非库存余额） */
export interface WmsTransferItemDTO extends BaseDTO {
  /** 所属调拨单 ID */
  orderId?: number;
  /** 行号（单据内唯一） */
  lineNo?: number;
  /** SKU ID */
  skuId?: number;
  /** SKU 编码（写入时快照） */
  skuCode?: string;
  /** SKU 名称（写入时快照） */
  skuName?: string;
  /** 批次号 */
  batchNo?: string;
  /** 效期 */
  expiryDate?: string;
  /** 计划数量 */
  planQty?: number;
  /** 累计实发数量（作业进度，非库存余额） */
  shippedQty?: number;
  /** 累计实收数量（作业进度，非库存余额） */
  receivedQty?: number;
  /** 备注 */
  remark?: string;
  /** 明细行版本号（发运 / 收货回写进度 CAS） */
  version?: number;
}

/** 调拨单；detail 接口按后端开关装配明细与 TRANSFER 流水 */
export interface WmsTransferDTO extends BaseDTO {
  /** 调拨单号（发号器生成，创建后不可变） */
  code?: string;
  /** 调拨类型 */
  transferType?: WmsTransferType;
  /** 单据状态 */
  status?: WmsTransferStatus;
  /** 调出仓 ID */
  fromWarehouseId?: number;
  /** 调出仓名称（写入时快照） */
  fromWarehouseName?: string;
  /** 调入仓 ID */
  toWarehouseId?: number;
  /** 调入仓名称（写入时快照） */
  toWarehouseName?: string;
  /** 来源业务单号 */
  sourceOrderNo?: string;
  /** 计划发运时间 */
  planDate?: string;
  /** 调出确认时间 */
  shipTime?: string;
  /** 调入确认时间 */
  receiveTime?: string;
  /** 备注 */
  remark?: string;
  /** 单据版本号（所有动作 CAS） */
  version?: number;
  items?: WmsTransferItemDTO[];
  stockRecords?: WmsCoreStockRecordDTO[];
}

/** 调拨单分页查询参数 */
export interface WmsTransferQuery extends PageParams {
  code?: string;
  transferType?: WmsTransferType;
  status?: WmsTransferStatus;
  fromWarehouseId?: number;
  toWarehouseId?: number;
  sourceOrderNo?: string;
  sort?: string[];
}

/** 计划明细录入行；id 存在表示更新已有明细行 */
export interface WmsTransferItemInput {
  id?: number;
  lineNo: number;
  skuId: number;
  skuCode?: string;
  skuName?: string;
  batchNo?: string;
  expiryDate?: string;
  planQty: number;
  remark?: string;
}

/** 新增 / 修改调拨单（仅 CREATED 可编辑，更新必须回传 version） */
export interface WmsTransferUpsertParams extends BaseUpsertParams {
  transferType?: WmsTransferType;
  fromWarehouseId?: number;
  toWarehouseId?: number;
  sourceOrderNo?: string;
  planDate?: string;
  remark?: string;
  version?: number;
  /** 不传表示不改明细 */
  items?: WmsTransferItemInput[];
  removedItemIds?: number[];
  /** 仅支持 planDate / sourceOrderNo 置空 */
  updateNullFields?: string[];
}

/** 单据级动作入参（transit / complete / cancel 只需 id 与 version） */
export interface WmsTransferActionParams {
  orderId: number;
  version: number;
}

/** 发运行：按调出仓 LPN 与数量逐笔扣减 */
export interface WmsTransferShipLine {
  lpnId: number;
  /** 调出 LPN 当前版本，用于库存 CAS */
  lpnVersion: number;
  qty: number;
  remark?: string;
}

export interface WmsTransferShipItem {
  itemId: number;
  lines: WmsTransferShipLine[];
}

export interface WmsTransferShipParams extends WmsTransferActionParams {
  items: WmsTransferShipItem[];
}

/** 收货行：按调入仓在途 LPN 上架，数量取 LPN 实有量 */
export interface WmsTransferReceiveLine {
  lpnId: number;
  targetLocationId: number;
  remark?: string;
}

export interface WmsTransferReceiveItem {
  itemId: number;
  lines: WmsTransferReceiveLine[];
}

export interface WmsTransferReceiveParams extends WmsTransferActionParams {
  items: WmsTransferReceiveItem[];
}

/** 动作统一出参：推进后的单据；库存变更明细由流水承载，前端不消费 */
export interface WmsTransferActionResult {
  order?: WmsTransferDTO;
  transferChanges?: Record<string, unknown>[];
  stockChanges?: Record<string, unknown>[];
}

/** 分页查询调拨单 */
export async function getWmsTransferPageApi(params: WmsTransferQuery) {
  return requestClient.post<PageResult<WmsTransferDTO>>(
    '/wms/transfer/page',
    params,
  );
}

/** 调拨单列表（用于下拉等，默认最多 200 条） */
export async function getWmsTransferListApi(params?: WmsTransferQuery) {
  return requestClient.post<WmsTransferDTO[]>(
    '/wms/transfer/list',
    params ?? {},
  );
}

/** 调拨单详情（装配计划明细与两端流水） */
export async function getWmsTransferDetailApi(id: number) {
  return requestClient.post<WmsTransferDTO>('/wms/transfer/detail', { id });
}

/** 新增 / 修改调拨单 */
export async function upsertWmsTransferApi(params: WmsTransferUpsertParams) {
  return requestClient.post<{ order: WmsTransferDTO }>(
    '/wms/transfer/upsert',
    params,
  );
}

/** 调拨发运：扣调出仓 LPN，建调入仓在途 LPN，两端流水同事务 */
export async function shipWmsTransferApi(params: WmsTransferShipParams) {
  return requestClient.post<WmsTransferActionResult>(
    '/wms/transfer/ship',
    params,
  );
}

/** 确认在途（仅改单据状态） */
export async function transitWmsTransferApi(params: WmsTransferActionParams) {
  return requestClient.post<WmsTransferActionResult>(
    '/wms/transfer/transit',
    params,
  );
}

/** 调入确认：在途 LPN 上架并写 PUTAWAY 流水 */
export async function receiveWmsTransferApi(params: WmsTransferReceiveParams) {
  return requestClient.post<WmsTransferActionResult>(
    '/wms/transfer/receive',
    params,
  );
}

/** 完成调拨（实收足且无在途 LPN） */
export async function completeWmsTransferApi(params: WmsTransferActionParams) {
  return requestClient.post<WmsTransferActionResult>(
    '/wms/transfer/complete',
    params,
  );
}

/** 取消未发运调拨单 */
export async function cancelWmsTransferApi(params: WmsTransferActionParams) {
  return requestClient.post<WmsTransferActionResult>(
    '/wms/transfer/cancel',
    params,
  );
}

async function transferWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

function optionGetter(
  key: keyof WebOptionGroup,
  fallback: WebOption[],
): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, transferWebOptionsApi)
    .then((groups) => (groups[key]?.length ? groups[key] : fallback))
    .catch(() => fallback);
}

/** 调拨类型下拉选项 */
export function getWmsTransferTypeOptions(): Promise<WebOption[]> {
  return optionGetter('types', WMS_TRANSFER_TYPE_OPTIONS);
}

/** 调拨单状态下拉选项 */
export function getWmsTransferStatusOptions(): Promise<WebOption[]> {
  return optionGetter('statuses', WMS_TRANSFER_STATUS_OPTIONS);
}
