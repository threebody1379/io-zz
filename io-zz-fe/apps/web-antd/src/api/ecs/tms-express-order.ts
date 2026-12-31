// 物流单（express order）模块接口
// 对接 ecs-server /ecs/tms/express-order/**
// 约定：POST + JSON body；物流单号（expressOrderNo）由后端生成，前端不接收也不传；
// 关联供应商只传 supplierId，展示时后端按 ID 批量回查档案。
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import type {
  LogisticsSupplierDTO,
  TmsSupplierType,
} from './tms-supplier';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/tms/express-order/web-options';

/** 物流状态（对应后端 ExpressOrder.Status） */
export type TmsExpressOrderStatus =
  | 'PENDING'
  | 'IN_TRANSIT'
  | 'DELIVERED'
  | 'SIGNED'
  | 'EXCEPTION'
  | 'CANCELLED';

/** 物流单实体 */
export interface ExpressOrderDTO extends BaseDTO {
  /** 物流单号（唯一，后端生成；创建后不可变） */
  expressOrderNo?: string;
  /** 物流供应商ID（tms_supplier.id） */
  supplierId?: number;
  /** 承运商运单号 */
  trackingNo?: string;
  /** 关联订单ID（order.id） */
  orderId?: number;
  /** 关联订单号（冗余，便于按订单号直接查物流单） */
  orderNo?: string;
  /** 物流状态 */
  status?: TmsExpressOrderStatus;
  /** 发货人 */
  senderName?: string;
  /** 发货电话 */
  senderPhone?: string;
  /** 发货地址 */
  senderAddress?: string;
  /** 收货人 */
  receiverName?: string;
  /** 收货电话（加密存储） */
  receiverPhone?: string;
  /** 收货地址 */
  receiverAddress?: string;
  /** 包裹件数 */
  quantity?: number;
  /** 计费重量（kg） */
  weight?: number;
  /** 运费 */
  freightAmount?: number;
  /** 发货时间 */
  shipTime?: string;
  /** 送达 / 签收时间 */
  deliveryTime?: string;
  /** 备注 */
  remark?: string;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 物流供应商档案（needSupplier=true 时按 ID 批量回查） */
  supplier?: LogisticsSupplierDTO;
}

/** 物流单分页查询参数 */
export interface ExpressOrderPageQuery extends PageParams {
  /** 物流单号（精确匹配） */
  expressOrderNo?: string;
  /** 承运商运单号（精确匹配） */
  trackingNo?: string;
  /** 物流供应商ID（精确匹配） */
  supplierId?: number;
  /** 关联订单ID（精确匹配） */
  orderId?: number;
  /** 关联订单号（精确匹配） */
  orderNo?: string;
  /** 物流状态（精确匹配） */
  status?: TmsExpressOrderStatus;
  /** 物流状态集合（IN 匹配） */
  statuses?: TmsExpressOrderStatus[];
  /** 发货时间起（闭区间，ISO 时间串） */
  shipTimeFrom?: string;
  /** 发货时间止（闭区间，ISO 时间串） */
  shipTimeTo?: string;
  /** 是否回查物流供应商档案（默认 true） */
  needSupplier?: boolean;
  /** 查询行数上限（列表下拉用） */
  limitSize?: number;
}

/** 物流单新增/修改参数（参考后端 ExpressOrderController.UpsertReq） */
export interface ExpressOrderUpsertParams extends BaseUpsertParams {
  /** 物流供应商ID（必填） */
  supplierId?: number;
  /** 承运商运单号 */
  trackingNo?: string;
  /** 关联订单ID */
  orderId?: number;
  /** 关联订单号 */
  orderNo?: string;
  /** 物流状态 */
  status?: TmsExpressOrderStatus;
  /** 发货人 */
  senderName?: string;
  /** 发货电话 */
  senderPhone?: string;
  /** 发货地址 */
  senderAddress?: string;
  /** 收货人 */
  receiverName?: string;
  /** 收货电话 */
  receiverPhone?: string;
  /** 收货地址 */
  receiverAddress?: string;
  /** 包裹件数 */
  quantity?: number;
  /** 计费重量（kg） */
  weight?: number;
  /** 运费 */
  freightAmount?: number;
  /** 发货时间 */
  shipTime?: string;
  /** 送达 / 签收时间 */
  deliveryTime?: string;
  /** 备注 */
  remark?: string;
  /** 需要显式置空的字段（Java 属性名） */
  updateNullFields?: string[];
}

/**
 * 承运商返回的当前状态（只读，不回写本地 status）
 * @description 由 /ecs/tms/express-order/status 返回；状态回填由后端定时同步 job 完成。
 */
export interface ExpressOrderStatusDTO {
  /** 物流单ID */
  expressOrderId?: number;
  /** 物流单号 */
  expressOrderNo?: string;
  /** 承运商运单号 */
  trackingNo?: string;
  /** 物流供应商ID */
  supplierId?: number;
  /** 承运商类型 */
  supplierType?: TmsSupplierType;
  /** 本地库中维护的状态 */
  localStatus?: TmsExpressOrderStatus;
  /** 承运商返回的当前状态 */
  channelStatus?: TmsExpressOrderStatus;
  /** 承运商原始状态编码 */
  rawStatus?: string;
  /** 状态描述 */
  description?: string;
  /** 状态时间 */
  time?: string;
}

/** 物流单 web-options 原始结构 */
async function expressOrderWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 物流状态下拉选项（web-options 缓存） */
export function getExpressOrderStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, expressOrderWebOptionsApi)
    .then((groups) => groups.statuses ?? [])
    .catch(() => []);
}

/** 分页查询物流单 */
export async function getExpressOrderPageApi(params: ExpressOrderPageQuery) {
  return requestClient.post<PageResult<ExpressOrderDTO>>(
    '/ecs/tms/express-order/page',
    params,
  );
}

/** 物流单详情（后端默认回查供应商档案） */
export async function getExpressOrderDetailApi(id: number) {
  return requestClient.post<ExpressOrderDTO>('/ecs/tms/express-order/detail', {
    id,
  });
}

/** 物流单列表（用于下拉选项等） */
export async function getExpressOrderListApi(params?: ExpressOrderPageQuery) {
  return requestClient.post<ExpressOrderDTO[]>(
    '/ecs/tms/express-order/list',
    params ?? {},
  );
}

/**
 * 向承运商查询运单当前状态（只读）
 * @param params.expressOrderId 物流单ID；params.trackingNo 可选，不传取物流单上的 tracking_no
 */
export async function queryExpressOrderStatusApi(params: {
  expressOrderId: number;
  trackingNo?: string;
}): Promise<ExpressOrderStatusDTO> {
  return requestClient.post<ExpressOrderStatusDTO>(
    '/ecs/tms/express-order/status',
    params,
  );
}

/**
 * 发货下单取号（手工补发 / 失败补偿）
 * @description 正常由履约事件自动触发；已有运单号的单据会拒绝重复下单。
 */
export async function dispatchExpressOrderApi(params: {
  expressOrderId: number;
}): Promise<{ expressOrder: ExpressOrderDTO }> {
  return requestClient.post<{ expressOrder: ExpressOrderDTO }>(
    '/ecs/tms/express-order/dispatch',
    params,
  );
}

/** 新增/修改物流单（幂等 upsert） */
export async function upsertExpressOrderApi(
  params: ExpressOrderUpsertParams,
) {
  return requestClient.post<{ expressOrder: ExpressOrderDTO }>(
    '/ecs/tms/express-order/upsert',
    params,
  );
}
