/**
 * LPN 库存单元（wms_lpn）模块接口
 * 对接 wms-server /wms/lpn/**；网关前缀 /api/wms → 8099。
 * 约定：POST + JSON body；LPN 只读，数量变更统一走 /wms/stock/**。
 */
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import type { WmsCoreLpnType } from './enums';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import { WMS_CORE_LPN_TYPE_OPTIONS } from './enums';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/wms/lpn/web-options';

/**
 * LPN 库存单元
 * @description 四态数量恒等式：availableQty + lockedQty + frozenQty = totalQty；
 * 数量为 BigDecimal，前端按 number 处理，展示统一保留 3 位小数。
 */
export interface WmsCoreLpnDTO extends BaseDTO {
  /** 可用数量 */
  availableQty?: number;
  /** 批次号 */
  batchNo?: string;
  /** LPN 编码 */
  code?: string;
  /** 创建时间 */
  createTime?: string;
  /** 有效期至 */
  expiryDate?: string;
  /** 冻结数量 */
  frozenQty?: number;
  /** 锁定数量 */
  lockedQty?: number;
  /** LPN 容器类型 */
  lpnType?: WmsCoreLpnType;
  /** 库位编码（冗余） */
  locationCode?: string;
  /** 库位 ID */
  locationId?: number;
  /** 生产日期 */
  productionDate?: string;
  /** 备注 */
  remark?: string;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 总数量 */
  totalQty?: number;
  /** 单件体积（快照） */
  unitVolume?: number;
  /** 单件重量（快照） */
  unitWeight?: number;
  /** 乐观锁版本（库存作业需回传） */
  version?: number;
  /** 仓库 ID */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
}

/** LPN 分页查询参数 */
export interface WmsCoreLpnQuery extends PageParams {
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** 批次号（精确匹配） */
  batchNo?: string;
  /** LPN 编码（精确匹配） */
  code?: string;
  /** LPN 编码（模糊匹配） */
  codeLike?: string;
  /** 有效期至（等于） */
  expiryDate?: string;
  /** 有效期至（大于等于） */
  expiryDateAfter?: string;
  /** 有效期至（小于等于） */
  expiryDateBefore?: string;
  /** 库位 ID */
  locationId?: number;
  /** LPN 容器类型 */
  lpnType?: WmsCoreLpnType;
  /** SKU编码（精确匹配） */
  skuCode?: string;
  /** SKU ID */
  skuId?: number;
  /** 仓库 ID */
  warehouseId?: number;
}

/** 分页查询 LPN */
export async function getWmsCoreLpnPageApi(params: WmsCoreLpnQuery) {
  return requestClient.post<PageResult<WmsCoreLpnDTO>>('/wms/lpn/page', params);
}

/** LPN 详情（id 必填） */
export async function getWmsCoreLpnDetailApi(id: number) {
  return requestClient.post<WmsCoreLpnDTO>('/wms/lpn/detail', { id });
}

/** LPN 列表（用于下拉等，默认最多 200 条） */
export async function getWmsCoreLpnListApi(params?: WmsCoreLpnQuery) {
  return requestClient.post<WmsCoreLpnDTO[]>('/wms/lpn/list', params ?? {});
}

async function lpnWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** LPN 容器类型下拉选项 */
export function getWmsCoreLpnTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, lpnWebOptionsApi)
    .then((groups) =>
      groups.lpnTypes?.length ? groups.lpnTypes : WMS_CORE_LPN_TYPE_OPTIONS,
    )
    .catch(() => WMS_CORE_LPN_TYPE_OPTIONS);
}
