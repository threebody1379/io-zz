// 购物车（cart_item）模块接口
// 对接 ecs-server /ecs/cart/**
// 约定：POST + JSON body；购物车按「会员 + 门店」隔离，是下单的唯一来源，
// 下单时由 order /process action=CREATE 传 cartItemIds，后端解析并清空已结算项。
import type { WebOption } from '../common';
import type { OrderDeliveryType, OrderItemType } from './order';
import type { TmsSupplierType } from './tms-supplier';

import { requestClient } from '#/api/request';

/** 购物车行按需回填的 SKU 概要（/cart/list 传 needSku=true） */
export interface CartSkuSummaryDTO {
  /** SKU ID */
  skuId?: number;
  /** SKU 名称 */
  name?: string;
  /** SKU 编码 */
  code?: string;
  /** SKU 图片 */
  image?: string;
  /** 销售价（元） */
  price?: number;
  /** 商品类型 */
  itemType?: OrderItemType;
  /** SKU 声明的可用履约方式 */
  deliveryMethods?: OrderDeliveryType[];
}

/** 购物车项（selected / features 由特性位 SELECTED 计算，非 DB 列） */
export interface CartItemDTO {
  id?: number;
  memberId?: number;
  storeId?: number;
  skuId?: number;
  quantity?: number;
  /** 行级履约方式覆盖（空表示下单时按 SKU 能力与收货地址推导） */
  deliveryType?: OrderDeliveryType;
  /** 行级承运商覆盖（空表示下单时按启用且已装配的供应商档案解析；仅快递行生效） */
  supplierType?: TmsSupplierType;
  remark?: string;
  /** 特性位掩码 */
  feature?: number;
  /** 是否已勾选（结算 / 下单只处理已勾选项） */
  selected?: boolean;
  features?: string[];
  /** needSku=true 时回填 */
  skuSummary?: CartSkuSummaryDTO;
}

/** 购物车列表查询（后端 ListReq） */
export interface CartListQuery {
  memberId?: number;
  storeId?: number;
  skuId?: number;
  /** 只返回已勾选 / 未勾选项 */
  selected?: boolean;
  /** 是否回填 SKU 概要 */
  needSku?: boolean;
  limitSize?: number;
}

/**
 * 加购 / 改购：无 id 时按（会员,门店,SKU,履约方式）去重并累加数量，有 id 时更新该行。
 * 加购行默认勾选由后端保证。
 */
export interface CartUpsertParams {
  id?: number;
  memberId: number;
  storeId: number;
  skuId?: number;
  quantity?: number;
  deliveryType?: OrderDeliveryType;
  /** 行级承运商（仅快递行生效；不传表示按启用档案解析） */
  supplierType?: TmsSupplierType;
  remark?: string;
}

/** 勾选 / 取消勾选 */
export interface CartSelectParams {
  ids: number[];
  selected: boolean;
  memberId: number;
}

/** 删除指定购物车项 */
export interface CartRemoveParams {
  ids: number[];
  memberId: number;
}

/** 清空购物车（不传 ids 时按会员 + 门店清空） */
export interface CartClearParams {
  memberId: number;
  storeId?: number;
  ids?: number[];
}

/** 预结算请求（与下单同口径，只读不改购物车） */
export interface CartSettleParams {
  memberId: number;
  storeId: number;
  /** 指定结算项；为空则结算该会员该门店下全部已勾选项 */
  cartItemIds?: number[];
  receiverAddressId?: number;
  discounts?: {
    amount?: number;
    bearer?: string;
    name?: string;
    type?: string;
  }[];
}

/** 预结算明细行（SKU 快照 + 行履约方式解析） */
export interface CartSettleItemDTO {
  cartItemId?: number;
  skuId?: number;
  spuId?: number;
  name?: string;
  code?: string;
  image?: string;
  price?: number;
  itemType?: OrderItemType;
  quantity?: number;
  amount?: number;
  deliveryType?: OrderDeliveryType;
  /** 行级承运商 / 交付编码（与下单快照同口径） */
  supplierType?: TmsSupplierType;
  deliverCode?: string;
  remark?: string;
}

/** 预结算结果：明细 + 运费 + 优惠 + 应付 */
export interface CartSettleDTO {
  memberId?: number;
  storeId?: number;
  items?: CartSettleItemDTO[];
  freightAmount?: number;
  discountAmount?: number;
  itemAmount?: number;
  totalAmount?: number;
  payAmount?: number;
}

/** 购物车列表（收银台按会员 + 门店加载，needSku 回填商品概要） */
export async function getCartItemListApi(params: CartListQuery) {
  return requestClient.post<CartItemDTO[]>('/ecs/cart/list', params);
}

/** 加购 / 改购（幂等 upsert） */
export async function upsertCartItemApi(params: CartUpsertParams) {
  return requestClient.post<{ cartItem: CartItemDTO }>(
    '/ecs/cart/upsert',
    params,
  );
}

/** 勾选 / 取消勾选购物车项 */
export async function selectCartItemsApi(params: CartSelectParams) {
  return requestClient.post('/ecs/cart/select', params);
}

/** 删除购物车项 */
export async function removeCartItemsApi(params: CartRemoveParams) {
  return requestClient.post('/ecs/cart/remove', params);
}

/** 清空购物车 */
export async function clearCartApi(params: CartClearParams) {
  return requestClient.post('/ecs/cart/clear', params);
}

/** 预结算（与下单同口径的应付金额预览） */
export async function settleCartApi(params: CartSettleParams) {
  return requestClient.post<CartSettleDTO>('/ecs/cart/settle', params);
}

/**
 * 购物车字典：supplierTypes 只含当前租户下启用且适配器已装配的承运商，
 * 供下单页 / 购物车逐行选择，避免选出必然无法履约的类型。
 */
export async function getCartSupplierTypeOptionsApi() {
  return requestClient.post<{ supplierTypes: WebOption[] }>(
    '/ecs/cart/web-options',
    {},
  );
}
