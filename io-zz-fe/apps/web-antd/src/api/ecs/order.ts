// 订单模块接口
// 对接 ecs-server /ecs/order/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；子表 order_item 全量覆盖
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';
import { cachedWebOptions } from '../../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/order/web-options';

/** 订单状态 */
export type OrderStatus =
  | 'PENDING'
  | 'PAID'
  | 'SHIPPED'
  | 'COMPLETED'
  | 'CANCELLED';

/** 订单项（子表） */
export interface OrderItemDTO extends BaseDTO {
  /** 所属订单ID */
  orderId?: number;
  /** 商品ID */
  productId?: number;
  /** 商品名称（下单时快照） */
  productName?: string;
  /** SKU 编码（下单时快照） */
  skuCode?: string;
  /** 单价 */
  price?: number;
  /** 购买数量 */
  quantity?: number;
  /** 小计金额 */
  amount?: number;
}

/** 订单实体 */
export interface OrderDTO extends BaseDTO {
  /** 订单号（业务唯一） */
  orderNo?: string;
  /** 会员ID */
  memberId?: number;
  /** 会员名称 */
  memberName?: string;
  /** 订单总金额 */
  totalAmount?: number;
  /** 实付金额 */
  payAmount?: number;
  /** 订单状态 */
  orderStatus?: OrderStatus;
  /** 收货人 */
  receiverName?: string;
  /** 收货电话（加密存储，列表展示为明文） */
  receiverPhone?: string;
  /** 收货地址 */
  receiverAddress?: string;
  /** 订单项子表 */
  items?: OrderItemDTO[];
}

/** 订单分页查询参数 */
export interface OrderPageQuery extends PageParams {
  /** 订单号（精确匹配） */
  orderNo?: string;
  /** 会员ID */
  memberId?: number;
  /** 订单状态 */
  orderStatus?: OrderStatus;
  /** 是否返回订单项子表 */
  needItems?: boolean;
}

/** 订单新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface OrderUpsertParams extends BaseUpsertParams {
  orderNo?: string;
  memberId?: number;
  memberName?: string;
  totalAmount?: number;
  payAmount?: number;
  orderStatus?: OrderStatus;
  receiverName?: string;
  receiverPhone?: string;
  receiverAddress?: string;
  /** 订单项子表（全量覆盖） */
  items?: OrderItemDTO[];
}

/** 订单字典（web-options） */
async function orderWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getOrderPageApi(params: OrderPageQuery) {
  return requestClient.post<PageResult<OrderDTO>>('/ecs/order/page', params);
}

/** 详情 */
export async function getOrderDetailApi(id: number) {
  return requestClient.post<OrderDTO>('/ecs/order/detail', { id, needItems: true });
}

/** 新增/修改（幂等 upsert） */
export async function upsertOrderApi(params: OrderUpsertParams) {
  return requestClient.post<{ order: OrderDTO }>('/ecs/order/upsert', params);
}

/** 订单状态下拉选项（web-options 缓存） */
export function getOrderStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, orderWebOptionsApi)
    .then((groups) => groups.orderStatuses ?? [])
    .catch(() => []);
}

/** 特性位下拉选项 */
export function getOrderFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, orderWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
