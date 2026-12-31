/**
 * 库存流水（wms_stock_record）模块接口
 * 对接 wms-server /wms/stock-record/**；append-only，无 upsert 入口。
 */
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import type {
  WmsCoreSourceType,
  WmsCoreStockBizType,
  WmsCoreStockDirection,
} from './enums';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import {
  WMS_CORE_SOURCE_TYPE_OPTIONS,
  WMS_CORE_STOCK_BIZ_TYPE_OPTIONS,
  WMS_CORE_STOCK_DIRECTION_OPTIONS,
} from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/stock-record/web-options';

/** 流水数量快照（审计用，禁止据此做业务判断） */
export interface WmsCoreQuantitySnapshot {
  /** 仓库维度三态数量前后值 */
  wh?: {
    availableAfter?: number;
    availableBefore?: number;
    frozenAfter?: number;
    frozenBefore?: number;
    lockedAfter?: number;
    lockedBefore?: number;
  };
  /** LPN 维度四态数量前后值 */
  lpn?: {
    availableAfter?: number;
    availableBefore?: number;
    frozenAfter?: number;
    frozenBefore?: number;
    lockedAfter?: number;
    lockedBefore?: number;
    totalAfter?: number;
    totalBefore?: number;
  };
}

/** 库存流水（只读） */
export interface WmsCoreStockRecordDTO extends BaseDTO {
  /** 批次号（快照） */
  batchNo?: string;
  /** 业务类型 */
  bizType?: WmsCoreStockBizType;
  /** 变动数量（正数，方向看 direction） */
  changeQty?: number;
  /** 流水编码 */
  code?: string;
  /** 创建时间 */
  createTime?: string;
  /** 方向 */
  direction?: WmsCoreStockDirection;
  /** 有效期至（快照） */
  expiryDate?: string;
  /** 冻结单 ID */
  freezeId?: number;
  /** 冻结单号（冗余） */
  freezeNo?: string;
  /** 库位编码（冗余） */
  locationCode?: string;
  /** 库位 ID */
  locationId?: number;
  /** LPN 编码（冗余） */
  lpnCode?: string;
  /** LPN ID */
  lpnId?: number;
  /** 生产日期（快照） */
  productionDate?: string;
  /** 数量快照 */
  quantitySnapshot?: WmsCoreQuantitySnapshot;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** 业务原因 */
  reason?: string;
  /** 备注 */
  remark?: string;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 来源单据 ID */
  sourceId?: number;
  /** 来源明细行 ID */
  sourceItemId?: number;
  /** 来源类型 */
  sourceType?: WmsCoreSourceType;
  /** 目标库位编码（冗余） */
  targetLocationCode?: string;
  /** 目标库位 ID */
  targetLocationId?: number;
  /** 仓库 ID */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
}

/** 库存流水分页查询参数 */
export interface WmsCoreStockRecordQuery extends PageParams {
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 批次号 */
  batchNo?: string;
  /** 业务类型 */
  bizType?: WmsCoreStockBizType;
  /** 创建时间（小于等于） */
  createTimeBefore?: string;
  /** 创建时间（大于等于） */
  createTimeAfter?: string;
  /** 方向 */
  direction?: WmsCoreStockDirection;
  /** 冻结单 ID */
  freezeId?: number;
  /** 流水编码（精确匹配） */
  code?: string;
  /** 库位 ID */
  locationId?: number;
  /** LPN 编码（精确匹配） */
  lpnCode?: string;
  /** LPN ID */
  lpnId?: number;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** 来源单据 ID */
  sourceId?: number;
  /** 来源类型 */
  sourceType?: WmsCoreSourceType;
  /** SKU ID */
  skuId?: number;
  /** 目标库位 ID */
  targetLocationId?: number;
  /** 仓库 ID */
  warehouseId?: number;
}

/** 分页查询库存流水 */
export async function getWmsCoreStockRecordPageApi(
  params: WmsCoreStockRecordQuery,
) {
  return requestClient.post<PageResult<WmsCoreStockRecordDTO>>(
    '/wms/stock-record/page',
    params,
  );
}

/** 流水详情（id 必填） */
export async function getWmsCoreStockRecordDetailApi(id: number) {
  return requestClient.post<WmsCoreStockRecordDTO>('/wms/stock-record/detail', {
    id,
  });
}

/** 流水列表（只读，默认最多 200 条） */
export async function getWmsCoreStockRecordListApi(
  params?: WmsCoreStockRecordQuery,
) {
  return requestClient.post<WmsCoreStockRecordDTO[]>(
    '/wms/stock-record/list',
    params ?? {},
  );
}

async function stockRecordWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 业务类型下拉选项 */
export function getWmsCoreStockBizTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, stockRecordWebOptionsApi)
    .then((groups) =>
      groups.bizTypes?.length
        ? groups.bizTypes
        : WMS_CORE_STOCK_BIZ_TYPE_OPTIONS,
    )
    .catch(() => WMS_CORE_STOCK_BIZ_TYPE_OPTIONS);
}

/** 变动方向下拉选项 */
export function getWmsCoreStockDirectionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, stockRecordWebOptionsApi)
    .then((groups) =>
      groups.directions?.length
        ? groups.directions
        : WMS_CORE_STOCK_DIRECTION_OPTIONS,
    )
    .catch(() => WMS_CORE_STOCK_DIRECTION_OPTIONS);
}

/** 来源类型下拉选项 */
export function getWmsCoreSourceTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, stockRecordWebOptionsApi)
    .then((groups) =>
      groups.sourceTypes?.length
        ? groups.sourceTypes
        : WMS_CORE_SOURCE_TYPE_OPTIONS,
    )
    .catch(() => WMS_CORE_SOURCE_TYPE_OPTIONS);
}
