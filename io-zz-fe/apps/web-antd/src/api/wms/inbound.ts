/**
 * 入库单（wms_inbound_order / wms_inbound_item）模块接口，对接 wms-server /wms/inbound/**。
 * 约定：POST + JSON body；upsert 更新必须回传 version，明细行更新回传行 version；
 * 动作端点（到货 / 收货 / 上架 / 完成 / 取消）由后端处理器校验状态并推进版本。
 * 单据只记录计划与作业进度，库存真源在 LPN 与 append-only 的 stock_record。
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
  WmsCoreLpnType,
  WmsInboundPartnerType,
  WmsInboundSourceOrderType,
  WmsInboundStatus,
  WmsInboundType,
} from './enums';
import type { WmsCoreLpnDTO } from './lpn';
import type { WmsCoreStockRecordDTO } from './stock-record';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_INBOUND_PARTNER_TYPE_OPTIONS,
  WMS_INBOUND_SOURCE_ORDER_TYPE_OPTIONS,
  WMS_INBOUND_STATUS_OPTIONS,
  WMS_INBOUND_TYPE_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/inbound/web-options';

/** 页面动作（对应后端 InboundProcessor.Action 的小写形式） */
export type WmsInboundAction =
  | 'arrive'
  | 'cancel'
  | 'complete'
  | 'putaway'
  | 'receive';

/** 入库单明细：计划行 + 累计实收进度（非库存余额） */
export interface WmsInboundItemDTO extends BaseDTO {
  /** 实际批次以 LPN 为准，此处仅计划快照 */
  batchNo?: string;
  /** 创建时间 */
  createTime?: string;
  /** 计划效期 */
  expiryDate?: string;
  /** 行号：单据内唯一，创建后不可变 */
  lineNo?: number;
  /** 备注 */
  remark?: string;
  /** 累计实收数量（作业进度，禁止用于库存判断） */
  receivedQty?: number;
  /** 计划数量 */
  planQty?: number;
  /** SKU 编码（写入时冗余快照） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU 名称（写入时冗余快照） */
  skuName?: string;
  /** 乐观锁版本号（修改已存在行时由后端校验） */
  version?: number;
}

/** 入库单；detail 接口自动装配 items 与 stockRecords */
export interface WmsInboundOrderDTO extends BaseDTO {
  /** 入库类型 */
  inboundType?: WmsInboundType;
  /** 计划明细（needItems=true 时装配） */
  items?: WmsInboundItemDTO[];
  /** 入库单号（租户内唯一，创建后不可修改，留空由发号器生成） */
  code?: string;
  /** 计划到货时间 */
  planDate?: string;
  /** 往来方 ID（不建跨服务外键） */
  partnerId?: number;
  /** 往来方类型 */
  partnerType?: WmsInboundPartnerType;
  /** 往来方名称（写入时冗余快照） */
  partnerName?: string;
  /** 备注 */
  remark?: string;
  /** 来源单据类型 */
  sourceOrderType?: WmsInboundSourceOrderType;
  /** 来源业务单号 */
  sourceOrderNo?: string;
  /** 单据状态（由服务层按收货 / 上架进度推进） */
  status?: WmsInboundStatus;
  /** 执行流水（sourceType=INBOUND，append-only） */
  stockRecords?: WmsCoreStockRecordDTO[];
  /** 目标仓库 ID */
  warehouseId?: number;
  /** 仓库名称（写入时冗余快照） */
  warehouseName?: string;
  /** 乐观锁版本号（动作与修改均需回传） */
  version?: number;
}

/** 入库单分页查询参数 */
export interface WmsInboundOrderQuery extends PageParams {
  /** 入库单号（精确匹配） */
  code?: string;
  /** 入库类型 */
  inboundType?: WmsInboundType;
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 往来方 ID */
  partnerId?: number;
  /** 往来方类型 */
  partnerType?: WmsInboundPartnerType;
  /** 来源单据类型 */
  sourceOrderType?: WmsInboundSourceOrderType;
  /** 来源业务单号（精确匹配） */
  sourceOrderNo?: string;
  /** 单据状态 */
  status?: WmsInboundStatus;
  /** 目标仓库 ID */
  warehouseId?: number;
}

/** 入库明细输入行（新增不传 id；已存在行回传 id 与 version） */
export interface WmsInboundItemInput {
  /** 计划批次号 */
  batchNo?: string;
  /** 计划效期（yyyy-MM-dd） */
  expiryDate?: string;
  /** 已存在行 ID */
  id?: number;
  /** 行号（单据内唯一） */
  lineNo: number;
  /** 备注 */
  remark?: string;
  /** 计划数量（必须大于 0） */
  planQty: number;
  /** SKU 编码（冗余快照，可由页面一并提交） */
  skuCode?: string;
  /** SKU ID（必填） */
  skuId: number;
  /** SKU 名称（冗余快照，可由页面一并提交） */
  skuName?: string;
}

/** 入库单新增 / 修改参数（仅业务字段 + 可选 id，审计字段由后端注入） */
export interface WmsInboundUpsertParams extends BaseUpsertParams {
  /** 入库单号（创建时留空由发号器生成，创建后不可修改） */
  code?: string;
  /** 入库类型（新增必填） */
  inboundType?: WmsInboundType;
  /** 计划明细：不传表示不改，传则按行 id 区分新增 / 修改 */
  items?: WmsInboundItemInput[];
  /** 来源单据类型（新增缺省 OTHER） */
  sourceOrderType?: WmsInboundSourceOrderType;
  /** 来源业务单号 */
  sourceOrderNo?: string;
  /** 往来方 ID（可空，清空需配合 updateNullFields） */
  partnerId?: number;
  /** 往来方类型（新增按入库类型缺省） */
  partnerType?: WmsInboundPartnerType;
  /** 往来方名称（冗余快照） */
  partnerName?: string;
  /** 计划到货时间（ISO-8601：yyyy-MM-ddTHH:mm:ss） */
  planDate?: string;
  /** 备注 */
  remark?: string;
  /** 需要移除的明细行 ID（仅未收货行） */
  removedItemIds?: number[];
  /** 显式置空字段；后端仅允许 planDate / partnerId */
  updateNullFields?: string[];
  /** 更新必传（列表 / 详情返回的版本号） */
  version?: number;
  /** 目标仓库 ID（新增必填） */
  warehouseId?: number;
}

/** 动作统一出参：推进后的单据 + 库存动作返回（仅收货 / 上架有 change） */
export interface WmsInboundActionResult {
  change?: {
    lpn?: WmsCoreLpnDTO;
    stockRecord?: WmsCoreStockRecordDTO;
  };
  order?: WmsInboundOrderDTO;
}

/** 仅 orderId + version 的动作（到货 / 完成 / 取消） */
export interface WmsInboundOrderActionParams {
  orderId: number;
  version: number;
}

/** 收货参数：按明细行建在途或直达库位的 LPN */
export interface WmsInboundReceiveParams {
  /** 计划批次覆盖（不传取明细计划值） */
  batchNo?: string;
  /** 计划效期覆盖（不传取明细计划值） */
  expiryDate?: string;
  /** 明细行 ID */
  itemId: number;
  /** 自定义 LPN 编码（不传由发号器生成） */
  lpnCode?: string;
  /** LPN 容器类型 */
  lpnType?: WmsCoreLpnType;
  /** 传了表示收货即上架，LPN 直接落库位 */
  locationId?: number;
  /** 入库单 ID */
  orderId: number;
  /** 本次收货数量（累计不得超过计划量） */
  qty: number;
  /** 生产日期 */
  productionDate?: string;
  /** 备注 */
  remark?: string;
  /** 单件体积 */
  unitVolume?: number;
  /** 单件重量 */
  unitWeight?: number;
}

/** 上架参数：把本单收货生成的在途 LPN 落到目标库位 */
export interface WmsInboundPutawayParams {
  /** 在途 LPN ID */
  lpnId: number;
  /** 收货后的 LPN 版本号（乐观锁） */
  lpnVersion: number;
  /** 入库单 ID */
  orderId: number;
  /** 备注 */
  remark?: string;
  /** 目标库位 ID */
  targetLocationId: number;
}

/** 分页查询入库单 */
export async function getWmsInboundPageApi(params: WmsInboundOrderQuery) {
  return requestClient.post<PageResult<WmsInboundOrderDTO>>(
    '/wms/inbound/page',
    params,
  );
}

/** 入库单列表（用于下拉等，默认最多 200 条） */
export async function getWmsInboundListApi(params?: WmsInboundOrderQuery) {
  return requestClient.post<WmsInboundOrderDTO[]>(
    '/wms/inbound/list',
    params ?? {},
  );
}

/** 入库单详情（自动装配明细 items 与执行流水 stockRecords） */
export async function getWmsInboundDetailApi(id: number) {
  return requestClient.post<WmsInboundOrderDTO>('/wms/inbound/detail', { id });
}

/** 新增 / 修改入库单 */
export async function upsertWmsInboundApi(params: WmsInboundUpsertParams) {
  return requestClient.post<{ order: WmsInboundOrderDTO }>(
    '/wms/inbound/upsert',
    params,
  );
}

/** 到货：CREATED → ARRIVED */
export async function arriveWmsInboundApi(params: WmsInboundOrderActionParams) {
  return requestClient.post<WmsInboundActionResult>(
    '/wms/inbound/arrive',
    params,
  );
}

/** 收货：按明细行收货，生成 LPN 与 IN 流水 */
export async function receiveWmsInboundApi(params: WmsInboundReceiveParams) {
  return requestClient.post<WmsInboundActionResult>(
    '/wms/inbound/receive',
    params,
  );
}

/** 上架：在途 LPN 落库位 */
export async function putawayWmsInboundApi(params: WmsInboundPutawayParams) {
  return requestClient.post<WmsInboundActionResult>(
    '/wms/inbound/putaway',
    params,
  );
}

/** 完成：全部收足且无在途 LPN 后推进到 COMPLETED */
export async function completeWmsInboundApi(
  params: WmsInboundOrderActionParams,
) {
  return requestClient.post<WmsInboundActionResult>(
    '/wms/inbound/complete',
    params,
  );
}

/** 取消：仅未收货单据可取消 */
export async function cancelWmsInboundApi(params: WmsInboundOrderActionParams) {
  return requestClient.post<WmsInboundActionResult>(
    '/wms/inbound/cancel',
    params,
  );
}

async function inboundWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 入库类型下拉选项 */
export function getWmsInboundTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, inboundWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : WMS_INBOUND_TYPE_OPTIONS,
    )
    .catch(() => WMS_INBOUND_TYPE_OPTIONS);
}

/** 入库单状态下拉选项 */
export function getWmsInboundStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, inboundWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : WMS_INBOUND_STATUS_OPTIONS,
    )
    .catch(() => WMS_INBOUND_STATUS_OPTIONS);
}

/** 来源单据类型下拉选项 */
export function getWmsInboundSourceOrderTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, inboundWebOptionsApi)
    .then((groups) =>
      groups.sourceOrderTypes?.length
        ? groups.sourceOrderTypes
        : WMS_INBOUND_SOURCE_ORDER_TYPE_OPTIONS,
    )
    .catch(() => WMS_INBOUND_SOURCE_ORDER_TYPE_OPTIONS);
}

/** 往来方类型下拉选项 */
export function getWmsInboundPartnerTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, inboundWebOptionsApi)
    .then((groups) =>
      groups.partnerTypes?.length
        ? groups.partnerTypes
        : WMS_INBOUND_PARTNER_TYPE_OPTIONS,
    )
    .catch(() => WMS_INBOUND_PARTNER_TYPE_OPTIONS);
}
