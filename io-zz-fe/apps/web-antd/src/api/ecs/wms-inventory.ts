// 商品库存台账（wms_inventory）模块接口
// 对接 ecs-server /ecs/wms/inventory/**
// 约定：POST + JSON body；upsert 幂等；审计字段由后端注入
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
} from '../common';

import { requestClient } from '#/api/request';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/wms/inventory/web-options';

/**
 * 商品库存台账实体
 * @description 按 (仓库, SKU) 维度记录库存；availableQty 可用 / lockedQty 锁定 / totalQty 总量；
 * totalQty 由后端按 availableQty + lockedQty 计算，前端只读；safetyStock 安全库存用于缺货预警。
 */
export interface WmsInventoryDTO extends BaseDTO {
  /** 库存编码（唯一） */
  code?: string;
  /** 商品SKU ID */
  skuId?: number;
  /** SKU编码（冗余） */
  skuCode?: string;
  /** SKU名称（冗余） */
  skuName?: string;
  /** 仓库ID */
  warehouseId?: number;
  /** 仓库名称（冗余） */
  warehouseName?: string;
  /** 可用数量 */
  availableQty?: number;
  /** 锁定数量 */
  lockedQty?: number;
  /** 总数量（可用+锁定） */
  totalQty?: number;
  /** 安全库存 */
  safetyStock?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
}

/** 库存分页查询参数 */
export interface WmsInventoryPageQuery extends PageParams {
  /** 库存编码（精确匹配） */
  code?: string;
  /** 商品SKU ID */
  skuId?: number;
  /** SKU编码（精确匹配） */
  skuCode?: string;
  /** SKU名称（模糊匹配，后端映射 skuNameLike） */
  skuName?: string;
  /** 仓库ID */
  warehouseId?: number;
  /** 仓库名称（模糊匹配，后端映射 warehouseNameLike） */
  warehouseName?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否只查低于安全库存 */
  belowSafetyStock?: boolean;
}

/** 库存新增/修改参数
 * @description 数量(可用/锁定/总量)只能经「记录变动」(process)变更，upsert 不允许直接改，故此处不含数量字段。
 */
export interface WmsInventoryUpsertParams extends BaseUpsertParams {
  /** 库存编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 商品SKU ID（必填） */
  skuId: number;
  /** SKU编码（冗余，随 SKU 选择回填） */
  skuCode?: string;
  /** SKU名称（冗余，随 SKU 选择回填） */
  skuName?: string;
  /** 仓库ID（必填） */
  warehouseId: number;
  /** 仓库名称（冗余，随仓库选择回填） */
  warehouseName?: string;
  /** 安全库存 */
  safetyStock?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 分页查询库存 */
export async function getWmsInventoryPageApi(params: WmsInventoryPageQuery) {
  return requestClient.post<PageResult<WmsInventoryDTO>>('/ecs/wms/inventory/page', params);
}

/** 库存详情 */
export async function getWmsInventoryDetailApi(id: number) {
  return requestClient.post<WmsInventoryDTO>('/ecs/wms/inventory/detail', { id });
}

/** 库存列表（用于下拉选项等） */
export async function getWmsInventoryListApi(params?: WmsInventoryPageQuery) {
  return requestClient.post<WmsInventoryDTO[]>('/ecs/wms/inventory/list', params ?? {});
}

/** 新增/修改库存（幂等 upsert） */
export async function upsertWmsInventoryApi(params: WmsInventoryUpsertParams) {
  return requestClient.post<{ inventory: WmsInventoryDTO }>('/ecs/wms/inventory/upsert', params);
}

/** 库存状态下拉选项（复用通用启用/禁用字典） */
export function getWmsInventoryStatusOptions(): Promise<{ code: string; name: string }[]> {
  return requestClient.post<{ statuses: { code: string; name: string }[] }>(OPTIONS_PATH).then(
    (res) => res.statuses ?? [],
  );
}
