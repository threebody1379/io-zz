// 正向订单（order）模块接口
// 对接 ecs-server /ecs/order/**（网关前缀 /ecs，后端 @RequestMapping("/order")）
// 约定：POST + JSON body；查询 page/list/detail/stat，维护 upsert，交易动作统一 /process 按 action 分发
// 金额（商品金额 / 优惠 / 应付 / 实收）一律由后端按明细计算，前端不传衍生金额字段
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type { MerchantDTO } from './merchant';
import type { MerchantStoreDTO } from './store';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/order/web-options';

/** 明细商品类型（对应后端 Sku.ProductType） */
export type OrderItemType = 'PHYSICAL' | 'VIRTUAL';

/**
 * 行履约状态（对应后端 OrderItem.FulfillStatus）
 * 各行独立流转：PENDING → FULFILLING → COMPLETED；虚拟商品发放即完成可直接跳到 COMPLETED
 */
export type OrderItemFulfillStatus = 'COMPLETED' | 'FULFILLING' | 'PENDING';

/** 来源平台（对应后端 Order.Platform） */
export type OrderPlatform = 'SELF';

/** 交易场景（对应后端 Order.TradeScene） */
export type OrderTradeScene = 'OFFLINE' | 'ONLINE';

/** 履约方式（对应后端 Sku.DeliveryType，行级权威口径） */
export type OrderDeliveryType = 'EXPRESS' | 'PICKUP' | 'VERIFY' | 'VIRTUAL';

/** 订单状态（对应后端 Order.Status） */
export type OrderStatus =
  | 'CANCELLED'
  | 'CLOSED'
  | 'COMPLETED'
  | 'FULFILLING'
  | 'PAID'
  | 'PARTIAL_PAID'
  | 'PENDING'
  | 'REFUNDED'
  | 'REFUNDING'
  | 'SHIPPED';

/** 支付状态（对应后端 Order.PayStatus） */
export type OrderPayStatus =
  | 'PAID'
  | 'PARTIAL'
  | 'PARTIAL_REFUNDED'
  | 'REFUNDED'
  | 'UNPAID';

/** 币种（对应后端 io.zz.support.common.enums.Currency） */
export type OrderCurrency = 'CNY';

/** 订单特性（对应后端 Order.Feature） */
export type OrderFeature = 'ABNORMAL' | 'RECONCILED';

/** 订单动作（对应后端 OrderProcessor.Action） */
export type OrderAction =
  | 'CANCEL'
  | 'CREATE'
  | 'EXCHANGE'
  | 'FULFILL'
  | 'PAY'
  | 'QUERY'
  | 'REFUND';

/** 支付方式（对应后端 OrderPayment.PayMethod，组合支付时按方式拆多条收款记录） */
export type OrderPaymentMethod =
  | 'ALIPAY'
  | 'BALANCE'
  | 'BANK_CARD'
  | 'CASH'
  | 'OTHER'
  | 'POINT'
  | 'UNIONPAY'
  | 'WECHAT';

/** 收款状态（对应后端 OrderPayment.Status） */
export type OrderPaymentStatus = 'PARTIAL_REFUNDED' | 'REFUNDED' | 'SUCCESS';

/** 订单明细（order_item，下单时快照） */
export interface OrderItemDTO extends BaseDTO {
  /** 所属订单ID */
  orderId?: number;
  /** 所属订单号 */
  orderNo?: string;
  /** 商品SKU ID */
  skuId?: number;
  /** 商品SPU ID */
  spuId?: number;
  /** 明细商品类型（下单时快照）：PHYSICAL 实物 / VIRTUAL 虚拟 */
  itemType?: OrderItemType;
  /** 本行履约方式（行级权威；同一订单各行可不同） */
  deliveryType?: OrderDeliveryType;
  /** 本行履约状态（各行独立，同一订单可处于不同阶段） */
  fulfillStatus?: OrderItemFulfillStatus;
  /** 商品名称（快照） */
  productName?: string;
  /** SKU 编码（快照） */
  skuCode?: string;
  /** 商品图片（快照） */
  image?: string;
  /** 规格描述（快照） */
  spec?: string;
  /** 计量单位 */
  unit?: string;
  /** 单价 */
  price?: number;
  /** 购买数量 */
  quantity?: number;
  /** 小计 = price × quantity */
  amount?: number;
  /** 本行分摊优惠 */
  discountAmount?: number;
  /** 本行实付 = amount - discountAmount */
  payAmount?: number;
  /** 本行已退金额 */
  refundAmount?: number;
  /** 使用开始日期 */
  startDate?: string;
  /** 使用结束日期 */
  endDate?: string;
  /** 备注 */
  remark?: string;
}

/** 订单收款记录（order_payment，只含成功收款） */
export interface OrderPaymentDTO extends BaseDTO {
  /** 所属订单ID */
  orderId?: number;
  /** 所属订单号 */
  orderNo?: string;
  /** 支付单号 */
  payNo?: string;
  /** 渠道类型（WECHAT / ALIPAY / UNIONPAY / MOCK） */
  channelType?: string;
  /** 渠道编码快照 */
  channelCode?: string;
  /** 渠道场景快照 */
  payScene?: string;
  /** 商户ID快照（merchant.id） */
  merchantId?: number;
  /** 门店ID快照（merchant_store.id） */
  storeId?: number;
  /** 支付方式（现金 / 微信 / 支付宝 / 银联 / 余额 / 积分 / 其它） */
  payMethod?: OrderPaymentMethod;
  /** 收款状态 */
  status?: OrderPaymentStatus;
  /** 支付金额 */
  amount?: number;
  /** 本笔已退金额 */
  refundAmount?: number;
  /** 币种 */
  currency?: OrderCurrency;
  /** 渠道侧交易号 */
  channelOrderNo?: string;
  /** 支付成功时间 */
  payTime?: string;
  /** 备注 */
  remark?: string;
}

/** 订单实体（对应后端 OrderService.OrderDTO） */
export interface OrderDTO extends BaseDTO {
  /** 订单号（后端生成，创建后不可变） */
  orderNo?: string;
  /** 来源平台 */
  sourcePlatform?: OrderPlatform;
  /** 商户ID */
  merchantId?: number;
  /** 会员ID */
  memberId?: number;
  /** 交易场景 */
  tradeScene?: OrderTradeScene;
  /** 收银终端号（线下） */
  terminalNo?: string;
  /** 收银员ID */
  cashierId?: number;
  /** 订单状态 */
  status?: OrderStatus;
  /** 支付状态 */
  payStatus?: OrderPayStatus;
  /** 币种 */
  currency?: OrderCurrency;
  /** 订单行数 */
  itemCount?: number;
  /** 商品总件数 */
  totalQuantity?: number;
  /** 商品金额 */
  itemAmount?: number;
  /** 运费 */
  freightAmount?: number;
  /** 优惠金额 */
  discountAmount?: number;
  /** 订单总金额 */
  totalAmount?: number;
  /** 应付金额 */
  payAmount?: number;
  /** 实收金额 */
  paidAmount?: number;
  /** 已退金额 */
  refundAmount?: number;
  /** 收货人 */
  receiverName?: string;
  /** 收货电话 */
  receiverPhone?: string;
  /** 省 */
  receiverProvince?: string;
  /** 省编码 */
  receiverProvinceCode?: string;
  /** 市 */
  receiverCity?: string;
  /** 市编码 */
  receiverCityCode?: string;
  /** 区/县 */
  receiverDistrict?: string;
  /** 区/县编码 */
  receiverDistrictCode?: string;
  /** 镇/街道 */
  receiverTown?: string;
  /** 镇编码 */
  receiverTownCode?: string;
  /** 详细地址 */
  receiverDetail?: string;
  /** 买家留言 */
  buyerRemark?: string;
  /** 卖家备注 */
  sellerRemark?: string;
  /** 备注 */
  remark?: string;
  /** 取消原因 */
  cancelReason?: string;
  /** 下单时间 */
  orderTime?: string;
  /** 待支付超时时间 */
  expireTime?: string;
  /** 支付时间 */
  payTime?: string;
  /** 发货 / 履约开始时间 */
  deliveryTime?: string;
  /** 完成时间 */
  finishTime?: string;
  /** 取消时间 */
  cancelTime?: string;
  /** 关闭时间 */
  closeTime?: string;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 已启用特性 */
  features?: OrderFeature[];
  /** 商户档案（needMerchant=true 时按 merchantId 回查） */
  merchant?: MerchantDTO;
  /** 门店ID（merchant_store.id） */
  storeId?: number;
  /** 门店档案（needMerchant=true 时按 storeId 回查） */
  store?: MerchantStoreDTO;
  /** 订单明细 */
  items?: OrderItemDTO[];
  /** 收款记录 */
  payments?: OrderPaymentDTO[];
}

/** 订单分页/列表查询参数（对应后端 OrderService.ListReq / PageReq） */
export interface OrderPageQuery extends PageParams {
  /** 订单ID（精确） */
  id?: number;
  /** 订单ID集合 */
  ids?: number[];
  /** 订单号（精确） */
  orderNo?: string;
  /** 订单号（模糊） */
  orderNoLike?: string;
  /** 明细商品类型（命中至少含一行该类型商品的订单） */
  itemType?: OrderItemType;
  /** 来源平台 */
  sourcePlatform?: OrderPlatform;
  /** 商户ID */
  merchantId?: number;
  /** 门店ID */
  storeId?: number;
  /** 会员ID */
  memberId?: number;
  /** 交易场景 */
  tradeScene?: OrderTradeScene;
  /** 订单状态 */
  status?: OrderStatus;
  /** 订单状态集合 */
  statuses?: OrderStatus[];
  /** 支付状态 */
  payStatus?: OrderPayStatus;
  /** 币种 */
  currency?: OrderCurrency;
  /** 所属组织ID */
  orgId?: number;
  /** 下单时间起（ISO 时间串） */
  orderTimeFrom?: string;
  /** 下单时间止（ISO 时间串） */
  orderTimeTo?: string;
  /** 是否回填订单明细 */
  needItems?: boolean;
  /** 是否回填收款记录 */
  needPayments?: boolean;
  /** 是否回填优惠明细 */
  needDiscounts?: boolean;
  /** 是否回查商户 / 门店档案，补编码与名称 */
  needMerchant?: boolean;
  /** 排序，形如 id__DESC；缺省后端按 id DESC */
  sort?: string[];
}

/** 订单列表查询参数（不分页） */
export type OrderListQuery = {
  /** 最多返回条数（后端默认 200） */
  limitSize?: number;
} & Omit<OrderPageQuery, 'page' | 'pageSize' | 'sort'>;

/**
 * 订单动作请求（对应后端 OrderController#process）。
 * 约定：整个请求体即动作参数（{@code Map<String,Object>}），{@code action} 之外的字段平铺在 body 顶层，
 * 由各处理器（{@code OrderProcessor#params(Class)}）自行解析自己关心的字段，未识别字段忽略。
 */
export interface OrderProcessParams {
  /** 动作（必填） */
  action: OrderAction;
  /** 订单ID（与 orderNo 二选一，建单无需传） */
  id?: number;
  /** 订单号（与 id 二选一，建单无需传） */
  orderNo?: string;
  /** 其余动作参数（memberId / merchantId / storeId / receiverAddressId / items（含行级 deliveryType）/ buyerRemark / reason / channelCode / refundAmount / clientIp / itemIds / status 等）平铺在 body 顶层 */
  [key: string]: unknown;
}

/** 下单明细（商品快照与金额由后端回查计算，前端只传标识 / 数量 / 行级履约方式） */
export interface OrderCreateItemParams {
  /** 商品SKU ID（goods_sku.id） */
  skuId: number;
  /** 购买数量（>0） */
  quantity: number;
  /** 本行履约方式（虚拟商品恒 VIRTUAL；实物行须在 SKU 支持的 deliveryMethods 内，不传时后端按收货地址推导） */
  deliveryType?: OrderDeliveryType;
  /** 行备注 */
  remark?: string;
}

/** 下单请求（action=CREATE，整包平铺交给后端解析） */
export interface OrderCreateParams extends OrderProcessParams {
  action: 'CREATE';
  /** 会员ID（必填） */
  memberId: number;
  /** 商户ID（必填，归属 / 结算主体） */
  merchantId: number;
  /** 门店ID（必填，merchant_store.id，履约 / 对账 / 线下支付门店归属） */
  storeId: number;
  /** 收货地址ID（member_address.id，只用于取快照；任一行快递发货时必填，同时作为未显式指定行的缺省推导依据） */
  receiverAddressId?: number;
  /** 买家留言 */
  buyerRemark?: string;
  /** 下单商品（含行级履约方式；同一 SKU 多行后端合并数量，履约方式取首行） */
  items: OrderCreateItemParams[];
}

/** 订单动作返回（对应后端 OrderProcessor.ProcessResult） */
export interface OrderProcessResult {
  success: boolean;
  msg?: string;
  order?: OrderDTO;
  data?: Record<string, unknown>;
}

/** 订单状态兜底字典 */
export const ORDER_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待支付' },
  { code: 'PARTIAL_PAID', name: '部分支付' },
  { code: 'PAID', name: '已支付' },
  { code: 'FULFILLING', name: '履约中' },
  { code: 'SHIPPED', name: '已发货' },
  { code: 'COMPLETED', name: '已完成' },
  { code: 'CANCELLED', name: '已取消' },
  { code: 'CLOSED', name: '已关闭' },
  { code: 'REFUNDING', name: '退款中' },
  { code: 'REFUNDED', name: '已退款' },
];

/** 支付状态兜底字典 */
export const ORDER_PAY_STATUS_OPTIONS: WebOption[] = [
  { code: 'UNPAID', name: '未支付' },
  { code: 'PARTIAL', name: '部分支付' },
  { code: 'PAID', name: '已支付' },
  { code: 'PARTIAL_REFUNDED', name: '部分退款' },
  { code: 'REFUNDED', name: '已全额退款' },
];

/** 明细商品类型兜底字典（对应后端 Sku.ProductType） */
export const ORDER_ITEM_TYPE_OPTIONS: WebOption[] = [
  { code: 'PHYSICAL', name: '实物商品' },
  { code: 'VIRTUAL', name: '虚拟商品' },
];

/** 行履约状态兜底字典（对应后端 OrderItem.FulfillStatus） */
export const ORDER_ITEM_FULFILL_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待履约' },
  { code: 'FULFILLING', name: '履约中' },
  { code: 'COMPLETED', name: '已履约' },
];

/** 交易场景兜底字典 */
export const ORDER_TRADE_SCENE_OPTIONS: WebOption[] = [
  { code: 'ONLINE', name: '线上' },
  { code: 'OFFLINE', name: '线下门店' },
];

/** 币种兜底字典 */
export const ORDER_CURRENCY_OPTIONS: WebOption[] = [
  { code: 'CNY', name: '人民币' },
];

/** 收款状态兜底字典 */
export const ORDER_PAYMENT_STATUS_OPTIONS: WebOption[] = [
  { code: 'SUCCESS', name: '支付成功' },
  { code: 'PARTIAL_REFUNDED', name: '部分退款' },
  { code: 'REFUNDED', name: '已全额退款' },
];

/** 支付方式兜底字典（对应后端 OrderPayment.PayMethod） */
export const ORDER_PAY_METHOD_OPTIONS: WebOption[] = [
  { code: 'CASH', name: '现金' },
  { code: 'WECHAT', name: '微信支付' },
  { code: 'ALIPAY', name: '支付宝' },
  { code: 'UNIONPAY', name: '银联' },
  { code: 'BANK_CARD', name: '银行卡' },
  { code: 'BALANCE', name: '账户余额' },
  { code: 'POINT', name: '积分抵扣' },
  { code: 'OTHER', name: '其它' },
];

/** 订单 web-options 原始请求 */
async function orderWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/**
 * 订单字典（web-options 缓存，含内置兜底）
 */
export function getOrderWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, orderWebOptionsApi).catch(() => ({
    itemTypes: ORDER_ITEM_TYPE_OPTIONS,
    statuses: ORDER_STATUS_OPTIONS,
    payStatuses: ORDER_PAY_STATUS_OPTIONS,
    tradeScenes: ORDER_TRADE_SCENE_OPTIONS,
    deliveryTypes: ORDER_DELIVERY_TYPE_OPTIONS,
    currencies: ORDER_CURRENCY_OPTIONS,
    fulfillStatuses: ORDER_ITEM_FULFILL_STATUS_OPTIONS,
  }));
}

/** 行履约状态下拉选项 */
export function getOrderItemFulfillStatusOptions(): Promise<WebOption[]> {
  return getOrderWebOptions()
    .then((groups) =>
      groups.fulfillStatuses?.length
        ? groups.fulfillStatuses
        : ORDER_ITEM_FULFILL_STATUS_OPTIONS,
    )
    .catch(() => ORDER_ITEM_FULFILL_STATUS_OPTIONS);
}

/** 订单状态下拉选项 */
export function getOrderStatusOptions(): Promise<WebOption[]> {
  return getOrderWebOptions()
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ORDER_STATUS_OPTIONS,
    )
    .catch(() => ORDER_STATUS_OPTIONS);
}

/** 支付状态下拉选项 */
export function getOrderPayStatusOptions(): Promise<WebOption[]> {
  return getOrderWebOptions()
    .then((groups) =>
      groups.payStatuses?.length
        ? groups.payStatuses
        : ORDER_PAY_STATUS_OPTIONS,
    )
    .catch(() => ORDER_PAY_STATUS_OPTIONS);
}

/** 交易场景下拉选项 */
export function getOrderTradeSceneOptions(): Promise<WebOption[]> {
  return getOrderWebOptions()
    .then((groups) =>
      groups.tradeScenes?.length
        ? groups.tradeScenes
        : ORDER_TRADE_SCENE_OPTIONS,
    )
    .catch(() => ORDER_TRADE_SCENE_OPTIONS);
}

/** 分页查询订单 */
export async function getOrderPageApi(params: OrderPageQuery) {
  return requestClient.post<PageResult<OrderDTO>>('/ecs/order/page', params);
}

/** 订单列表（不分页，用于下拉等） */
export async function getOrderListApi(params?: OrderListQuery) {
  return requestClient.post<OrderDTO[]>('/ecs/order/list', params ?? {});
}

/** 订单详情（回填明细 / 收款 / 门店） */
export async function getOrderDetailApi(id: number) {
  return requestClient.post<OrderDTO>('/ecs/order/detail', { id });
}

/** 订单动作（下单 / 发起支付 / 取消 / 发起退款 / 换货 / 明细履约等） */
export async function processOrderApi(params: OrderProcessParams) {
  return requestClient.post<OrderProcessResult>('/ecs/order/process', params);
}

/**
 * 明细履约请求（action=FULFILL）：可按行分批提交，同一订单各行允许处于不同履约阶段。
 * 订单主状态由后端按所有行聚合回写，前端不传。
 */
export interface OrderFulfillParams extends OrderProcessParams {
  action: 'FULFILL';
  /** 订单ID（与 orderNo 二选一） */
  id?: number;
  /** 订单号（与 id 二选一） */
  orderNo?: string;
  /** 本次履约的明细ID（必须都属于该订单） */
  itemIds: number[];
  /** 目标状态：FULFILLING 发货/发放中，COMPLETED 确认收货/核销/虚拟到账 */
  status: 'COMPLETED' | 'FULFILLING';
  /** 备注 */
  remark?: string;
}

/** 明细履约（按行推进履约状态，支持虚拟先履约、实物后履约） */
export async function fulfillOrderApi(params: OrderFulfillParams) {
  return requestClient.post<OrderProcessResult>('/ecs/order/process', params);
}

/**
 * 扫码 / 在线渠道收款（action=PAY）。
 * amount 为本次收款金额：不传即收清剩余待收，传小于待收的金额即部分支付（与现金组合收款）。
 */
export interface OrderPayParams extends OrderProcessParams {
  action: 'PAY';
  /** 订单ID（与 orderNo 二选一） */
  id?: number;
  /** 订单号（与 id 二选一） */
  orderNo?: string;
  /** 支付渠道编码（pay_channel.code，如 store-mock / wxpay-mini） */
  channelCode: string;
  /** 本次支付金额（>0 且不超过待收金额；不传即收清剩余待收） */
  amount?: number;
  /** 下单客户端IP */
  clientIp?: string;
}

/**
 * 渠道收款（action=PAY）：
 * 扫码渠道返回 payNo / codeUrl / payParams，主扫场景据此渲染二维码；
 * 现金渠道（pay_channel.type=CASH）直接返回 payStatus=SUCCESS，收款即刻入账。
 */
export async function payOrderByChannelApi(params: OrderPayParams) {
  return requestClient.post<OrderProcessResult>('/ecs/order/process', params);
}

/** 下单（action=CREATE：选择会员 / 商户 / 商品明细与每行履约方式，整包提交；商品快照与金额由后端回查计算） */
export async function createOrderApi(params: OrderCreateParams) {
  return requestClient.post<OrderProcessResult>('/ecs/order/process', params);
}

/** 履约方式兜底字典 */
export const ORDER_DELIVERY_TYPE_OPTIONS: WebOption[] = [
  { code: 'EXPRESS', name: '快递发货' },
  { code: 'PICKUP', name: '门店自提' },
  { code: 'VERIFY', name: '到店核销' },
  { code: 'VIRTUAL', name: '虚拟发货' },
];

/** 履约方式下拉选项（字典缺失或为空时回退内置字典） */
export function getOrderDeliveryTypeOptions(): Promise<WebOption[]> {
  return getOrderWebOptions()
    .then((groups) =>
      groups.deliveryTypes?.length
        ? groups.deliveryTypes
        : ORDER_DELIVERY_TYPE_OPTIONS,
    )
    .catch(() => ORDER_DELIVERY_TYPE_OPTIONS);
}

/**
 * 明细商品类型字典（含 ext.availableDeliveryTypes：该类型可用的履约方式，
 * 与后端 Sku.ProductType 同口径；字典缺失/失败回退内置字典，此时由前端兜底映射补齐）。
 */
export function getOrderItemTypeOptions(): Promise<WebOption[]> {
  return getOrderWebOptions()
    .then((groups) =>
      groups.itemTypes?.length ? groups.itemTypes : ORDER_ITEM_TYPE_OPTIONS,
    )
    .catch(() => ORDER_ITEM_TYPE_OPTIONS);
}
