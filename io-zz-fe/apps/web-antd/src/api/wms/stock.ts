/**
 * 库存变更（wms-server /wms/stock/**）接口
 * @description LPN 数量只能经这里变更：收货 / 上架 / 移库 / 占用 / 释放 / 出库 / 盘点调整 / 冻结 / 解冻。
 * 所有动作都在同一事务内追加一条库存流水；version 为乐观锁期望值，必须从 LPN/冻结单详情回传。
 */
import type {
  WmsCoreLpnType,
  WmsCoreSourceType,
  WmsCoreStockBizType,
} from './enums';

import type { WmsCoreLpnDTO } from './lpn';
import type { WmsCoreStockRecordDTO } from './stock-record';
import type { WmsCoreStockFreezeDTO } from './stock-freeze';

import { requestClient } from '#/api/request';

/** 库存变更动作 */
export type WmsCoreStockAction =
  | 'adjust'
  | 'freeze'
  | 'move'
  | 'putaway'
  | 'receive'
  | 'release'
  | 'reserve'
  | 'ship'
  | 'unfreeze';

/** 首次收货（新建 LPN）：qty 必须大于 0 */
export interface WmsCoreReceiveReq {
  /** 批次号 */
  batchNo?: string;
  /** 业务类型，仅 PURCHASE_IN / RETURN_IN，默认 PURCHASE_IN */
  bizType?: WmsCoreStockBizType;
  /** LPN 编码，留空由后端发号 */
  code?: string;
  /** 有效期至（yyyy-MM-dd） */
  expiryDate?: string;
  /** LPN 容器类型，默认 PALLET */
  lpnType?: WmsCoreLpnType;
  /** 初始库位，留空表示在途/未上架 */
  locationId?: number;
  /** 生产日期（yyyy-MM-dd） */
  productionDate?: string;
  /** 入库数量（必填且大于 0） */
  qty: number;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** 业务原因 */
  reason?: string;
  /** 备注 */
  remark?: string;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU ID（必填） */
  skuId: number;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 来源单据 ID */
  sourceId?: number;
  /** 来源明细行 ID */
  sourceItemId?: number;
  /** 来源类型 */
  sourceType?: WmsCoreSourceType;
  /** 单件体积 */
  unitVolume?: number;
  /** 单件重量 */
  unitWeight?: number;
  /** 仓库 ID（必填） */
  warehouseId: number;
}

/** 上架 / 移库 / 占用 / 释放 / 出库 公共请求体 */
export interface WmsCoreChangeReq {
  /** LPN ID（必填） */
  lpnId: number;
  /** 关联业务单号（订单类动作必填） */
  relatedOrderNo?: string;
  /** 原因 */
  reason?: string;
  /** 备注 */
  remark?: string;
  /** 占用/释放/出库数量（大于 0） */
  qty?: number;
  /** 来源单据 ID（订单类动作必填） */
  sourceId?: number;
  /** 来源明细行 ID（占用/释放必填） */
  sourceItemId?: number;
  /** 来源类型（订单类动作固定 OUTBOUND） */
  sourceType?: WmsCoreSourceType;
  /** 目标库位 ID（上架/移库必填） */
  targetLocationId?: number;
  /** LPN 期望版本（从列表/详情回传，留空取当前版本） */
  version?: number;
}

/** 盘点调整：deltaQty 可正可负，但不能为 0 */
export interface WmsCoreAdjustReq {
  /** 有符号调整量（必填且不等于 0） */
  deltaQty: number;
  /** LPN ID */
  lpnId: number;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** 盘点原因 */
  reason?: string;
  /** 备注 */
  remark?: string;
  /** 来源单据 ID */
  sourceId?: number;
  /** 来源明细行 ID */
  sourceItemId?: number;
  /** 来源类型（如 STOCK_CHECK） */
  sourceType?: WmsCoreSourceType;
  /** LPN 期望版本 */
  version?: number;
}

/** 冻结：要求 LPN 已上架且冻结数量不超过可用数量 */
export interface WmsCoreFreezeReq {
  /** 冻结数量（大于 0） */
  freezeQty: number;
  /** LPN ID */
  lpnId: number;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** 冻结原因 */
  reason?: string;
  /** 备注 */
  remark?: string;
  /** 来源单据 ID */
  sourceId?: number;
  /** 来源明细行 ID */
  sourceItemId?: number;
  /** 来源类型 */
  sourceType?: WmsCoreSourceType;
  /** LPN 期望版本 */
  version?: number;
}

/** 解冻：version 为冻结单版本（不是 LPN 版本） */
export interface WmsCoreUnfreezeReq {
  /** 冻结单 ID */
  freezeId: number;
  /** 解冻数量（大于 0 且不超过剩余冻结量） */
  qty: number;
  /** 原因，留空继承冻结单原因 */
  reason?: string;
  /** 备注 */
  remark?: string;
  /** 来源单据 ID */
  sourceId?: number;
  /** 来源明细行 ID */
  sourceItemId?: number;
  /** 来源类型 */
  sourceType?: WmsCoreSourceType;
  /** 冻结单期望版本 */
  version?: number;
}

/** 库存变更返回值 */
export interface WmsCoreStockChangeResult {
  /** 仅冻结/解冻时非空 */
  freeze?: WmsCoreStockFreezeDTO;
  /** 变更后 LPN 最新态 */
  lpn?: WmsCoreLpnDTO;
  /** 本次追加的库存流水 */
  stockRecord?: WmsCoreStockRecordDTO;
}

/** 首次收货（建 LPN） */
export async function receiveWmsCoreStockApi(params: WmsCoreReceiveReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/receive',
    params,
  );
}

/** 上架（在途 → 库位） */
export async function putawayWmsCoreStockApi(params: WmsCoreChangeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/putaway',
    params,
  );
}

/** 库位转移 */
export async function moveWmsCoreStockApi(params: WmsCoreChangeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/move',
    params,
  );
}

/** 订单占用（可用 → 锁定） */
export async function reserveWmsCoreStockApi(params: WmsCoreChangeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/reserve',
    params,
  );
}

/** 订单释放（锁定 → 可用） */
export async function releaseWmsCoreStockApi(params: WmsCoreChangeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/release',
    params,
  );
}

/** 销售出库（扣锁定与总量） */
export async function shipWmsCoreStockApi(params: WmsCoreChangeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/ship',
    params,
  );
}

/** 盘点调整（deltaQty 可正可负） */
export async function adjustWmsCoreStockApi(params: WmsCoreAdjustReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/adjust',
    params,
  );
}

/** 冻结库存 */
export async function freezeWmsCoreStockApi(params: WmsCoreFreezeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/freeze',
    params,
  );
}

/** 解冻库存（含部分解冻） */
export async function unfreezeWmsCoreStockApi(params: WmsCoreUnfreezeReq) {
  return requestClient.post<WmsCoreStockChangeResult>(
    '/wms/stock/unfreeze',
    params,
  );
}
