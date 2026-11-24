/**
 * 安全库存策略（wms_stock_policy）模块接口，对接 wms-server /wms/stock-policy/**。
 * 说明：策略只维护安全库存阈值，库存数量以 LPN 为唯一真源；仓库+SKU 组合唯一且创建后不可修改。
 */
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
} from '../common';

import { requestClient } from '#/api/request';

/** 安全库存策略 */
export interface WmsCoreStockPolicyDTO extends BaseDTO {
  /** 备注 */
  remark?: string;
  /** 安全库存 */
  safetyStock?: number;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU ID（创建后不可修改） */
  skuId?: number;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 乐观锁版本（更新必传） */
  version?: number;
  /** 仓库 ID（创建后不可修改） */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
}

/** 安全库存策略分页查询参数 */
export interface WmsCoreStockPolicyQuery extends PageParams {
  /** list 接口返回条数上限（默认 200） */
  limitSize?: number;
  /** SKU编码（精确匹配） */
  skuCode?: string;
  /** SKU名称（模糊匹配，后端映射 skuNameLike） */
  skuNameLike?: string;
  /** SKU ID */
  skuId?: number;
  /** 仓库 ID */
  warehouseId?: number;
}

/** 安全库存策略新增/修改参数 */
export interface WmsCoreStockPolicyUpsertParams extends BaseUpsertParams {
  remark?: string;
  safetyStock?: number;
  /** 创建后不可修改 */
  skuCode: string;
  /** 创建后不可修改 */
  skuId: number;
  skuName?: string;
  version?: number;
  /** 创建后不可修改 */
  warehouseId: number;
  /** 显式置空字段，仅支持 remark */
  updateNullFields?: string[];
}

/** 分页查询安全库存策略 */
export async function getWmsCoreStockPolicyPageApi(
  params: WmsCoreStockPolicyQuery,
) {
  return requestClient.post<PageResult<WmsCoreStockPolicyDTO>>(
    '/wms/stock-policy/page',
    params,
  );
}

/** 策略详情（id 必填） */
export async function getWmsCoreStockPolicyDetailApi(id: number) {
  return requestClient.post<WmsCoreStockPolicyDTO>('/wms/stock-policy/detail', {
    id,
  });
}

/** 策略列表（默认最多 200 条） */
export async function getWmsCoreStockPolicyListApi(
  params?: WmsCoreStockPolicyQuery,
) {
  return requestClient.post<WmsCoreStockPolicyDTO[]>(
    '/wms/stock-policy/list',
    params ?? {},
  );
}

/** 新增/修改安全库存策略 */
export async function upsertWmsCoreStockPolicyApi(
  params: WmsCoreStockPolicyUpsertParams,
) {
  return requestClient.post<{ stockPolicy: WmsCoreStockPolicyDTO }>(
    '/wms/stock-policy/upsert',
    params,
  );
}
