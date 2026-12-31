/**
 * 出库单（wms_outbound_order / wms_outbound_item）模块接口，对接 wms-server /wms/outbound/**。
 * 约定：POST + JSON body；upsert 更新必须回传 version，明细行不回传 version（服务端按行 id 取最新）；
 * 动作端点（分配 / 拣货 / 复核 / 发货 / 完成 / 取消）由后端处理器校验状态并推进版本。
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
  WmsOutboundCheckStatus,
  WmsOutboundPickStatus,
  WmsOutboundReceiverType,
  WmsOutboundStatus,
  WmsOutboundType,
} from './enums';
import type { WmsCoreStockChangeResult } from './stock';
import type { WmsCoreStockRecordDTO } from './stock-record';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_OUTBOUND_CHECK_STATUS_OPTIONS,
  WMS_OUTBOUND_PICK_STATUS_OPTIONS,
  WMS_OUTBOUND_RECEIVER_TYPE_OPTIONS,
  WMS_OUTBOUND_STATUS_OPTIONS,
  WMS_OUTBOUND_TYPE_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/outbound/web-options';

/** 页面动作（对应后端 OutboundProcessor.Action 的小写形式） */
export type WmsOutboundAction =
  | 'allocate'
  | 'cancel'
  | 'check'
  | 'complete'
  | 'pick'
  | 'ship';

/** 出库单明细：计划行 + 累计拣货 / 复核进度（非库存余额） */
export interface WmsOutboundItemDTO extends BaseDTO {
  /** 指定批次，空表示由 FEFO 选型 */
  batchNo?: string;
  /** 累计复核通过数量（作业进度，禁止用于库存判断） */
  checkedQty?: number;
  /** 指定效期 */
  expiryDate?: string;
  /** 行号：单据内唯一，创建后不可变 */
  lineNo?: number;
  /** 备注 */
  remark?: string;
  /** 累计拣出数量（作业进度，禁止用于库存判断） */
  pickedQty?: number;
  /** 计划数量 */
  planQty?: number;
  /** SKU 编码（写入时冗余快照） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU 名称（写入时冗余快照） */
  skuName?: string;
  /** 乐观锁版本号 */
  version?: number;
}

/** 拣货任务：绑定库位 + LPN + SKU 的待拣数量，拣货只推进作业进度 */
export interface WmsOutboundPickTaskDTO extends BaseDTO {
  /** 拣货库位编码（冗余快照） */
  locationCode?: string;
  /** 拣货库位 ID */
  locationId?: number;
  /** LPN 号（冗余快照） */
  lpnCode?: string;
  /** LPN ID */
  lpnId?: number;
  /** 关联出库明细行 ID */
  outboundItemId?: number;
  /** 关联出库单 ID */
  outboundOrderId?: number;
  /** 应拣数量 */
  pickQty?: number;
  /** 已拣数量（作业进度，非库存余额） */
  pickedQty?: number;
  /** 拣货人（冗余快照） */
  operator?: string;
  /** 拣货人 ID */
  operatorId?: number;
  /** 拣货任务号 */
  code?: string;
  /** SKU 编码（冗余快照） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU 名称（冗余快照） */
  skuName?: string;
  /** 任务状态 */
  status?: WmsOutboundPickStatus;
  /** 来源波次 ID，直拣场景为空 */
  waveId?: number;
  /** 仓库名称（冗余快照） */
  warehouseName?: string;
  /** 仓库 ID */
  warehouseId?: number;
  /** 乐观锁版本号（拣货可传 taskVersion 校验） */
  version?: number;
}

/** 复核任务：拣货完成后生成，复核通过才允许发货 */
export interface WmsOutboundCheckTaskDTO extends BaseDTO {
  /** 应复核数量 */
  checkQty?: number;
  /** 已复核数量（作业进度，非库存余额） */
  checkedQty?: number;
  /** 复核任务号 */
  code?: string;
  /** LPN 号（冗余快照） */
  lpnCode?: string;
  /** LPN ID */
  lpnId?: number;
  /** 关联出库单 ID */
  outboundOrderId?: number;
  /** 复核人（冗余快照） */
  operator?: string;
  /** 复核人 ID */
  operatorId?: number;
  /** SKU 编码（冗余快照） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU 名称（冗余快照） */
  skuName?: string;
  /** 来源对象 ID（拣货任务 ID 或出库单 ID） */
  sourceId?: number;
  /** 来源类型：PICK_TASK / DIRECT */
  sourceType?: string;
  /** 任务状态 */
  status?: WmsOutboundCheckStatus;
  /** 仓库名称（冗余快照） */
  warehouseName?: string;
  /** 仓库 ID */
  warehouseId?: number;
  /** 乐观锁版本号（复核可传 taskVersion 校验） */
  version?: number;
}

/** 出库单；detail 接口自动装配明细、拣货 / 复核任务与执行流水 */
export interface WmsOutboundOrderDTO extends BaseDTO {
  /** 复核任务（needCheckTasks=true 时装配） */
  checkTasks?: WmsOutboundCheckTaskDTO[];
  /** 出库单号（租户内唯一，创建后不可修改，留空由发号器生成） */
  code?: string;
  /** 收货人 */
  consignee?: string;
  /** 收货人电话（加密存储，接口返回脱敏值） */
  consigneePhone?: string;
  /** 计划明细（needItems=true 时装配） */
  items?: WmsOutboundItemDTO[];
  /** 出库类型 */
  outboundType?: WmsOutboundType;
  /** 计划发货时间 */
  planDate?: string;
  /** 拣货任务（needPickTasks=true 时装配） */
  pickTasks?: WmsOutboundPickTaskDTO[];
  /** 收货方 ID（不建跨服务外键） */
  receiverId?: number;
  /** 收货方名称（写入时冗余快照） */
  receiverName?: string;
  /** 收货方类型 */
  receiverType?: WmsOutboundReceiverType;
  /** 备注 */
  remark?: string;
  /** 执行流水（sourceType=OUTBOUND，append-only） */
  stockRecords?: WmsCoreStockRecordDTO[];
  /** 单据状态 */
  status?: WmsOutboundStatus;
  /** 来源业务单号 */
  sourceOrderNo?: string;
  /** 收货地址 */
  deliveryAddress?: string;
  /** 出库仓库 ID */
  warehouseId?: number;
  /** 仓库名称（写入时冗余快照） */
  warehouseName?: string;
  /** 关联波次 ID，可空 */
  waveId?: number;
  /** 乐观锁版本号（编辑与动作均需回传） */
  version?: number;
}

/** 出库单分页查询参数 */
export interface WmsOutboundOrderQuery extends PageParams {
  /** 出库单号（精确匹配） */
  code?: string;
  /** 出库类型 */
  outboundType?: WmsOutboundType;
  /** 出库仓库 ID */
  warehouseId?: number;
  /** 来源业务单号（精确匹配） */
  sourceOrderNo?: string;
  /** 收货方类型 */
  receiverType?: WmsOutboundReceiverType;
  /** 收货方 ID */
  receiverId?: number;
  /** 波次 ID */
  waveId?: number;
  /** 单据状态 */
  status?: WmsOutboundStatus;
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
}

/** 出库明细输入行（新增不传 id；已存在行回传 id，不回传 version） */
export interface WmsOutboundItemInput {
  /** 指定批次，可空由 FEFO 选型 */
  batchNo?: string;
  /** 指定效期（yyyy-MM-dd） */
  expiryDate?: string;
  /** 已存在行 ID */
  id?: number;
  /** 行号（单据内唯一，创建后不可变） */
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

/** 出库单新增 / 修改参数（仅业务字段 + 可选 id，审计字段由后端注入） */
export interface WmsOutboundUpsertParams extends BaseUpsertParams {
  /** 出库单号（创建时留空由发号器生成，创建后不可修改） */
  code?: string;
  /** 出库类型（新增必填） */
  outboundType?: WmsOutboundType;
  /** 出库仓库 ID（新增必填） */
  warehouseId?: number;
  /** 来源业务单号 */
  sourceOrderNo?: string;
  /** 收货方类型 */
  receiverType?: WmsOutboundReceiverType;
  /** 收货方 ID（可空，清空需配合 updateNullFields） */
  receiverId?: number;
  /** 收货方名称（冗余快照） */
  receiverName?: string;
  /** 关联波次 ID（可空，清空需配合 updateNullFields） */
  waveId?: number;
  /** 收货人 */
  consignee?: string;
  /** 收货人电话（加密存储，新增时传入，编辑时不回填脱敏值） */
  consigneePhone?: string;
  /** 收货地址 */
  deliveryAddress?: string;
  /** 计划发货时间（ISO-8601：yyyy-MM-ddTHH:mm:ss） */
  planDate?: string;
  /** 备注 */
  remark?: string;
  /** 计划明细：不传表示不改，传则按行 id 区分新增 / 修改 */
  items?: WmsOutboundItemInput[];
  /** 需要移除的明细行 ID（仅未拣货行） */
  removedItemIds?: number[];
  /** 显式置空字段；后端仅允许 planDate / receiverId / waveId */
  updateNullFields?: string[];
  /** 更新必传（列表 / 详情返回的版本号） */
  version?: number;
}

/** 动作统一出参：推进后的单据 + 本次操作的任务与库存动作返回 */
export interface WmsOutboundActionResult {
  /** 本次复核任务（复核动作） */
  checkTask?: WmsOutboundCheckTaskDTO;
  /** 库存动作返回（分配 / 发货 / 取消） */
  changes?: WmsCoreStockChangeResult[];
  /** 推进后的出库单 */
  order?: WmsOutboundOrderDTO;
  /** 本次拣货任务（拣货动作） */
  pickTask?: WmsOutboundPickTaskDTO;
}

/** 仅 orderId + version 的动作（分配 / 发货 / 完成 / 取消） */
export interface WmsOutboundOrderActionParams {
  orderId: number;
  version: number;
}

/** 拣货参数：不传 qty 表示拣完该任务剩余量 */
export interface WmsOutboundPickParams {
  /** 出库单 ID */
  orderId: number;
  /** 本次拣货数量 */
  qty?: number;
  /** 拣货任务 ID */
  taskId: number;
  /** 任务版本号，传了由后端校验 */
  taskVersion?: number;
  /** 备注 */
  remark?: string;
}

/** 复核参数：passed=false 记录不通过，不写库存流水 */
export interface WmsOutboundCheckParams {
  /** 是否复核通过，不传视为通过 */
  passed?: boolean;
  /** 出库单 ID */
  orderId: number;
  /** 本次复核数量 */
  qty?: number;
  /** 复核任务 ID */
  taskId: number;
  /** 任务版本号，传了由后端校验 */
  taskVersion?: number;
  /** 备注 */
  remark?: string;
}

/** 分页查询出库单 */
export async function getWmsOutboundPageApi(params: WmsOutboundOrderQuery) {
  return requestClient.post<PageResult<WmsOutboundOrderDTO>>(
    '/wms/outbound/page',
    params,
  );
}

/** 出库单列表（用于下拉等，默认最多 200 条） */
export async function getWmsOutboundListApi(params?: WmsOutboundOrderQuery) {
  return requestClient.post<WmsOutboundOrderDTO[]>(
    '/wms/outbound/list',
    params ?? {},
  );
}

/** 出库单详情（自动装配明细、拣货 / 复核任务与执行流水） */
export async function getWmsOutboundDetailApi(id: number) {
  return requestClient.post<WmsOutboundOrderDTO>('/wms/outbound/detail', {
    id,
  });
}

/** 新增 / 修改出库单 */
export async function upsertWmsOutboundApi(params: WmsOutboundUpsertParams) {
  return requestClient.post<{ order: WmsOutboundOrderDTO }>(
    '/wms/outbound/upsert',
    params,
  );
}

/** 分配：CREATED → ALLOCATED，FEFO 选型 + ORDER_RESERVE + 生成拣货任务 */
export async function allocateWmsOutboundApi(
  params: WmsOutboundOrderActionParams,
) {
  return requestClient.post<WmsOutboundActionResult>(
    '/wms/outbound/allocate',
    params,
  );
}

/** 拣货：按拣货任务推进，拣完后复核任务由后端生成 */
export async function pickWmsOutboundApi(params: WmsOutboundPickParams) {
  return requestClient.post<WmsOutboundActionResult>(
    '/wms/outbound/pick',
    params,
  );
}

/** 复核：按复核任务推进，passed=false 记录不通过 */
export async function checkWmsOutboundApi(params: WmsOutboundCheckParams) {
  return requestClient.post<WmsOutboundActionResult>(
    '/wms/outbound/check',
    params,
  );
}

/** 发货：CHECKED → SHIPPED，ORDER_SHIP 扣减锁定库存 */
export async function shipWmsOutboundApi(params: WmsOutboundOrderActionParams) {
  return requestClient.post<WmsOutboundActionResult>(
    '/wms/outbound/ship',
    params,
  );
}

/** 完成：SHIPPED → COMPLETED */
export async function completeWmsOutboundApi(
  params: WmsOutboundOrderActionParams,
) {
  return requestClient.post<WmsOutboundActionResult>(
    '/wms/outbound/complete',
    params,
  );
}

/** 取消：仅未拣货单据可取消，已分配库存走 ORDER_RELEASE 释放 */
export async function cancelWmsOutboundApi(
  params: WmsOutboundOrderActionParams,
) {
  return requestClient.post<WmsOutboundActionResult>(
    '/wms/outbound/cancel',
    params,
  );
}

async function outboundWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 出库类型下拉选项 */
export function getWmsOutboundTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, outboundWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : WMS_OUTBOUND_TYPE_OPTIONS,
    )
    .catch(() => WMS_OUTBOUND_TYPE_OPTIONS);
}

/** 出库单状态下拉选项 */
export function getWmsOutboundStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, outboundWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : WMS_OUTBOUND_STATUS_OPTIONS,
    )
    .catch(() => WMS_OUTBOUND_STATUS_OPTIONS);
}

/** 收货方类型下拉选项 */
export function getWmsOutboundReceiverTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, outboundWebOptionsApi)
    .then((groups) =>
      groups.receiverTypes?.length
        ? groups.receiverTypes
        : WMS_OUTBOUND_RECEIVER_TYPE_OPTIONS,
    )
    .catch(() => WMS_OUTBOUND_RECEIVER_TYPE_OPTIONS);
}

/** 拣货任务状态下拉选项 */
export function getWmsOutboundPickStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, outboundWebOptionsApi)
    .then((groups) =>
      groups.pickStatuses?.length
        ? groups.pickStatuses
        : WMS_OUTBOUND_PICK_STATUS_OPTIONS,
    )
    .catch(() => WMS_OUTBOUND_PICK_STATUS_OPTIONS);
}

/** 复核任务状态下拉选项 */
export function getWmsOutboundCheckStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, outboundWebOptionsApi)
    .then((groups) =>
      groups.checkStatuses?.length
        ? groups.checkStatuses
        : WMS_OUTBOUND_CHECK_STATUS_OPTIONS,
    )
    .catch(() => WMS_OUTBOUND_CHECK_STATUS_OPTIONS);
}
