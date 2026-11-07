// 出入库流水（wms_stock_record）模块接口
// 对接 ecs-server /ecs/wms/stock-record/**
// 约定：POST + JSON body；流水 append-only，仅提供 record 写入（无 upsert）
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/wms/stock-record/web-options';

/** 库存变动业务类型 */
export type WmsStockBizType =
  | 'PURCHASE_IN'
  | 'RETURN_IN'
  | 'ORDER_RESERVE'
  | 'ORDER_RELEASE'
  | 'ORDER_SHIP'
  | 'ADJUST';

/** 流水方向 */
export type WmsStockDirection = 'IN' | 'NONE' | 'OUT';

/**
 * 出入库流水实体（append-only）
 * @description 每次库存变动写一条，记录变动前后可用/锁定数量；bizType 存枚举名。
 */
export interface WmsStockRecordDTO extends BaseDTO {
  /** 流水单号（唯一） */
  code?: string;
  /** 仓库ID */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
  /** 商品SKU ID */
  skuId?: number;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 业务类型（枚举名） */
  bizType?: WmsStockBizType;
  /** 方向：IN 实物入 / OUT 实物出 / NONE 状态变更 */
  direction?: WmsStockDirection;
  /** 变动数量（正数） */
  changeQty?: number;
  /** 变动前可用数量 */
  availableBefore?: number;
  /** 变动后可用数量 */
  availableAfter?: number;
  /** 变动前锁定数量 */
  lockedBefore?: number;
  /** 变动后锁定数量 */
  lockedAfter?: number;
  /** 关联业务单号（如订单号） */
  relatedOrderNo?: string;
  /** 备注 */
  remark?: string;
}

/** 流水分页查询参数 */
export interface WmsStockRecordPageQuery extends PageParams {
  /** 流水单号（精确匹配） */
  code?: string;
  /** 仓库ID */
  warehouseId?: number;
  /** 商品SKU ID */
  skuId?: number;
  /** SKU编码（精确匹配） */
  skuCode?: string;
  /** SKU名称（模糊匹配，后端映射 skuNameLike） */
  skuName?: string;
  /** 业务类型（枚举名） */
  bizType?: WmsStockBizType;
  /** 方向 */
  direction?: WmsStockDirection;
  /** 关联业务单号（如订单号） */
  relatedOrderNo?: string;
}

/** 记录库存变动请求参数 */
export interface WmsStockRecordReq {
  /** 仓库ID */
  warehouseId: number;
  /** 商品SKU ID */
  skuId: number;
  /** 业务类型 */
  bizType: WmsStockBizType;
  /** 变动数量（正数） */
  changeQty: number;
  /** 关联业务单号（如订单号） */
  relatedOrderNo?: string;
  /** 备注 */
  remark?: string;
}

/** 流水字典（web-options） */
async function wmsStockRecordWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询流水 */
export async function getWmsStockRecordPageApi(params: WmsStockRecordPageQuery) {
  return requestClient.post<PageResult<WmsStockRecordDTO>>('/ecs/wms/stock-record/page', params);
}

/** 流水详情 */
export async function getWmsStockRecordDetailApi(id: number) {
  return requestClient.post<WmsStockRecordDTO>('/ecs/wms/stock-record/detail', { id });
}

/** 流水列表（用于下拉选项等） */
export async function getWmsStockRecordListApi(params?: WmsStockRecordPageQuery) {
  return requestClient.post<WmsStockRecordDTO[]>('/ecs/wms/stock-record/list', params ?? {});
}

/** 库存变动处理结果（后端 InventoryService.process 返回） */
export interface WmsInventoryProcessResult {
  /** 交易流水号 */
  transNo?: string;
  /** 受影响的库存台账ID */
  inventoryId?: number;
  /** 上下文（处理器扩展信息） */
  context?: unknown;
  /** 是否成功 */
  success?: boolean;
}

/** 记录一次库存变动（经 process 完成台账原子变更 + 流水落库） */
export async function recordWmsStockApi(params: WmsStockRecordReq) {
  return requestClient.post<WmsInventoryProcessResult>('/ecs/wms/stock-record/record', params);
}

/** 业务类型下拉选项 */
export function getWmsStockBizTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, wmsStockRecordWebOptionsApi)
    .then((groups) => groups.bizTypes ?? [])
    .catch(() => []);
}

/** 方向下拉选项 */
export function getWmsStockDirectionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, wmsStockRecordWebOptionsApi)
    .then((groups) => groups.directions ?? [])
    .catch(() => []);
}
