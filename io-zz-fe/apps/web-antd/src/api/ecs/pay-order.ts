// 支付订单（pay_order）模块接口
// 对接 ecs-server /ecs/pay/order/**（网关前缀 /ecs，后端 @RequestMapping("/pay/order")）
// 约定：POST + JSON body；本模块页面只做只读查询（建单 / 下单 / 关单 / 退款等动作由业务服务走 /pay/order/process）
//
// 关键契约：
// - 支付单由业务方建单，payNo 后端生成；金额快照建单时的 amount / channelCode / payScene；
// - needChannel=true 时列表/详情回填 channel（渠道配置），展示渠道名称、类型用；
// - 状态流转：INIT → PAYING → SUCCESS → PARTIAL_REFUNDED / REFUNDED，另有 USER_PAYING / FAILED / CLOSED；
// - 退款单按 payOrderId 关联查询（见 pay-refund.ts），一张支付单可对应多张退款单。
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type { PayChannelDTO, PayChannelScene } from './pay-channel';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';
import { PAY_CHANNEL_SCENE_OPTIONS } from './pay-channel';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/pay/order/web-options';

/** 支付状态（对应后端 PayOrder.Status） */
export type PayOrderStatus =
  | 'CLOSED'
  | 'FAILED'
  | 'INIT'
  | 'PARTIAL_REFUNDED'
  | 'PAYING'
  | 'REFUNDED'
  | 'SUCCESS'
  | 'USER_PAYING';

/** 交易场景（对应后端 PayOrder.TradeScene） */
export type PayOrderTradeScene = 'OFFLINE' | 'ONLINE';

/** 币种（对应后端 io.zz.support.common.enums.Currency） */
export type PayOrderCurrency = 'CNY';

/** 支付单特性位（对应后端 PayOrder.Feature） */
export type PayOrderFeature = 'ABNORMAL' | 'RECONCILED';

/** 支付订单实体 */
export interface PayOrderDTO extends BaseDTO {
  /** 支付单号（唯一，后端生成） */
  payNo?: string;
  /** 业务类型（开放字符串，如 ORDER / RECHARGE） */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 交易场景 */
  tradeScene?: PayOrderTradeScene;
  /** 支付渠道编码（建单时快照） */
  channelCode?: string;
  /** 渠道场景快照 */
  payScene?: PayChannelScene;
  /** 商户ID（merchant.id，由门店档案回查） */
  merchantId?: number;
  /** 门店ID（merchant_store.id；渠道门店号与名称按此 ID 回查档案） */
  storeId?: number;
  /** 终端号 / 设备号 */
  terminalNo?: string;
  /** 收银员 ID（线下） */
  cashierId?: number;
  /** 会员 ID */
  memberId?: number;
  /** 支付标题 */
  subject?: string;
  /** 支付描述 */
  body?: string;
  /** 应付金额 */
  amount?: number;
  /** 实付金额（支付成功时回填） */
  paidAmount?: number;
  /** 已退款金额（由退款单累计回写） */
  refundAmount?: number;
  /** 币种 */
  currency?: PayOrderCurrency;
  /** 支付状态 */
  status?: PayOrderStatus;
  /** 渠道侧交易号 */
  channelOrderNo?: string;
  /** 下单客户端 IP */
  clientIp?: string;
  /** 渠道异步通知地址 */
  callbackUrl?: string;
  /** 支付过期时间 */
  expireTime?: string;
  /** 支付成功时间 */
  payTime?: string;
  /** 关闭时间 */
  closeTime?: string;
  /** 备注 */
  remark?: string;
  /** 所属组织 ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 已启用特性（后端按 feature 位计算，只读） */
  features?: PayOrderFeature[];
  /** 渠道配置（needChannel=true 时回填） */
  channel?: PayChannelDTO;
}

/** 支付订单分页查询参数 */
export interface PayOrderPageQuery extends PageParams {
  /** 支付单 ID（精确匹配） */
  id?: number;
  /** 支付单号（精确匹配） */
  payNo?: string;
  /** 业务类型（精确匹配） */
  bizType?: string;
  /** 业务单号（精确匹配） */
  bizNo?: string;
  /** 会员 ID（精确匹配） */
  memberId?: number;
  /** 渠道编码（精确匹配） */
  channelCode?: string;
  /** 交易场景（精确匹配） */
  tradeScene?: PayOrderTradeScene;
  /** 渠道场景（精确匹配） */
  payScene?: PayChannelScene;
  /** 商户ID（精确匹配） */
  merchantId?: number;
  /** 门店ID（精确匹配） */
  storeId?: number;
  /** 终端号（精确匹配） */
  terminalNo?: string;
  /** 收银员 ID（精确匹配） */
  cashierId?: number;
  /** 支付状态（精确匹配） */
  status?: PayOrderStatus;
  /** 是否回填渠道配置 */
  needChannel?: boolean;
  /** 排序，形如 id__DESC；缺省后端按 id DESC */
  sort?: string[];
}

/** 支付订单列表查询参数（不分页） */
export type PayOrderListQuery = {
  /** 最多返回条数（后端默认 200） */
  limitSize?: number;
} & Omit<PayOrderPageQuery, 'page' | 'pageSize' | 'sort'>;

/** 支付状态兜底字典（web-options 不可用时使用） */
export const PAY_ORDER_STATUS_OPTIONS: WebOption[] = [
  { code: 'INIT', name: '待支付' },
  { code: 'PAYING', name: '支付中' },
  { code: 'USER_PAYING', name: '用户支付中' },
  { code: 'FAILED', name: '支付失败' },
  { code: 'SUCCESS', name: '支付成功' },
  { code: 'CLOSED', name: '已关闭' },
  { code: 'PARTIAL_REFUNDED', name: '部分退款' },
  { code: 'REFUNDED', name: '已全额退款' },
];

/** 交易场景兜底字典 */
export const PAY_ORDER_TRADE_SCENE_OPTIONS: WebOption[] = [
  { code: 'ONLINE', name: '线上' },
  { code: 'OFFLINE', name: '线下门店' },
];

/** 币种兜底字典 */
export const PAY_ORDER_CURRENCY_OPTIONS: WebOption[] = [
  { code: 'CNY', name: '人民币' },
];

/** 支付单特性兜底字典 */
export const PAY_ORDER_FEATURE_OPTIONS: WebOption[] = [
  { code: 'RECONCILED', name: '已对账' },
  { code: 'ABNORMAL', name: '异常单' },
];

/** 支付订单 web-options 原始请求 */
async function payOrderWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/**
 * 支付订单字典（web-options 缓存，含内置兜底）
 */
export function getPayOrderWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, payOrderWebOptionsApi).catch(() => ({
    statuses: PAY_ORDER_STATUS_OPTIONS,
    features: PAY_ORDER_FEATURE_OPTIONS,
    currencies: PAY_ORDER_CURRENCY_OPTIONS,
    tradeScenes: PAY_ORDER_TRADE_SCENE_OPTIONS,
    payScenes: PAY_CHANNEL_SCENE_OPTIONS,
  }));
}

/** 支付状态下拉选项 */
export function getPayOrderStatusOptions(): Promise<WebOption[]> {
  return getPayOrderWebOptions()
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : PAY_ORDER_STATUS_OPTIONS,
    )
    .catch(() => PAY_ORDER_STATUS_OPTIONS);
}

/** 分页查询支付订单 */
export async function getPayOrderPageApi(params: PayOrderPageQuery) {
  return requestClient.post<PageResult<PayOrderDTO>>(
    '/ecs/pay/order/page',
    params,
  );
}

/** 支付订单列表（不分页，用于下拉选项等） */
export async function getPayOrderListApi(params?: PayOrderListQuery) {
  return requestClient.post<PayOrderDTO[]>(
    '/ecs/pay/order/list',
    params ?? {},
  );
}

/** 支付订单详情（回填渠道配置，便于展示渠道名称 / 类型） */
export async function getPayOrderDetailApi(id: number) {
  return requestClient.post<PayOrderDTO>('/ecs/pay/order/detail', {
    id,
    needChannel: true,
  });
}
