/**
 * 冻结单（wms_stock_freeze）模块接口
 * 对接 wms-server /wms/stock-freeze/**；只读，冻结/解冻动作走 /wms/stock/**。
 */
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import type { WmsCoreFreezeStatus } from './enums';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import { WMS_CORE_FREEZE_STATUS_OPTIONS } from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/stock-freeze/web-options';

/** 冻结单（含 LPN 快照字段，位置字段不随 LPN 转移刷新） */
export interface WmsCoreStockFreezeDTO extends BaseDTO {
  /** 批次号（快照） */
  batchNo?: string;
  /** 冻结单编码 */
  code?: string;
  /** 创建时间 */
  createTime?: string;
  /** 有效期至（快照） */
  expiryDate?: string;
  /** 冻结数量 */
  freezeQty?: number;
  /** 冻结单 ID */
  id: number;
  /** 库位编码（快照） */
  locationCode?: string;
  /** 库位 ID（快照） */
  locationId?: number;
  /** LPN 编码（冗余） */
  lpnCode?: string;
  /** LPN ID */
  lpnId?: number;
  /** 备注 */
  remark?: string;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** 已解冻数量 */
  releasedQty?: number;
  /** 解冻时间（全部释放时写入） */
  releaseTime?: string;
  /** 冻结原因 */
  reason?: string;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 状态（后端派生，不可写入） */
  status?: WmsCoreFreezeStatus;
  /** 乐观锁版本（解冻需回传） */
  version?: number;
  /** 仓库 ID */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
}

/** 冻结单分页查询参数 */
export interface WmsCoreStockFreezeQuery extends PageParams {
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 冻结单编码（精确匹配） */
  code?: string;
  /** 库位 ID */
  locationId?: number;
  /** LPN ID */
  lpnId?: number;
  /** 关联业务单号 */
  relatedOrderNo?: string;
  /** SKU ID */
  skuId?: number;
  /** 状态 */
  status?: WmsCoreFreezeStatus;
  /** 仓库 ID */
  warehouseId?: number;
}

/** 分页查询冻结单 */
export async function getWmsCoreStockFreezePageApi(
  params: WmsCoreStockFreezeQuery,
) {
  return requestClient.post<PageResult<WmsCoreStockFreezeDTO>>(
    '/wms/stock-freeze/page',
    params,
  );
}

/** 冻结单详情（id 必填） */
export async function getWmsCoreStockFreezeDetailApi(id: number) {
  return requestClient.post<WmsCoreStockFreezeDTO>('/wms/stock-freeze/detail', {
    id,
  });
}

/** 冻结单列表（只读，默认最多 200 条） */
export async function getWmsCoreStockFreezeListApi(
  params?: WmsCoreStockFreezeQuery,
) {
  return requestClient.post<WmsCoreStockFreezeDTO[]>(
    '/wms/stock-freeze/list',
    params ?? {},
  );
}

async function stockFreezeWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 冻结状态下拉选项 */
export function getWmsCoreFreezeStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, stockFreezeWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length
        ? groups.statuses
        : WMS_CORE_FREEZE_STATUS_OPTIONS,
    )
    .catch(() => WMS_CORE_FREEZE_STATUS_OPTIONS);
}
