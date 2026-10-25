// 支付退款单（pay_refund）模块接口
// 对接 ecs-server /ecs/pay/refund/**（网关前缀 /ecs，后端 @RequestMapping("/pay/refund")）
// 约定：POST + JSON body；后端只提供只读查询（发起/执行退款走 /pay/order/process 的 REFUND / REFUND_EXECUTE）
//
// 关键契约：
// - 一张支付订单可对应多张退款单，累计退款金额不超过支付金额；
// - 支付订单详情页通过 payOrderId 过滤查询关联退款单；
// - 状态流转：INIT → REFUNDING → SUCCESS / FAILED，INIT → CLOSED。
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';
import type { PayOrderDTO } from './pay-order';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/pay/refund/web-options';

/** 退款状态（对应后端 PayRefund.Status） */
export type PayRefundStatus =
  | 'CLOSED'
  | 'FAILED'
  | 'INIT'
  | 'REFUNDING'
  | 'SUCCESS';

/** 退款单特性位（对应后端 PayRefund.Feature） */
export type PayRefundFeature = 'RECONCILED';

/** 支付退款单实体 */
export interface PayRefundDTO extends BaseDTO {
  /** 退款单号（唯一，后端生成） */
  refundNo?: string;
  /** 支付订单 ID */
  payOrderId?: number;
  /** 支付单号（冗余） */
  payNo?: string;
  /** 业务类型（透传支付订单） */
  bizType?: string;
  /** 业务单号（业务侧退款申请号） */
  bizNo?: string;
  /** 支付渠道编码（快照） */
  channelCode?: string;
  /** 会员 ID */
  memberId?: number;
  /** 本次退款金额 */
  refundAmount?: number;
  /** 原支付订单金额（快照） */
  orderAmount?: number;
  /** 退款原因 */
  reason?: string;
  /** 退款状态 */
  status?: PayRefundStatus;
  /** 渠道退款单号 */
  channelRefundNo?: string;
  /** 渠道异步通知地址 */
  callbackUrl?: string;
  /** 退款成功时间 */
  refundTime?: string;
  /** 备注 */
  remark?: string;
  /** 所属组织 ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 已启用特性（后端按 feature 位计算，只读） */
  features?: PayRefundFeature[];
  /** 原支付单（needPayOrder=true 时回填） */
  payOrder?: PayOrderDTO;
}

/** 退款单分页查询参数 */
export interface PayRefundPageQuery extends PageParams {
  /** 退款单 ID（精确匹配） */
  id?: number;
  /** 退款单号（精确匹配） */
  refundNo?: string;
  /** 支付订单 ID（精确匹配，支付单详情查关联退款单使用） */
  payOrderId?: number;
  /** 支付单号（精确匹配） */
  payNo?: string;
  /** 业务类型（精确匹配） */
  bizType?: string;
  /** 业务单号（精确匹配） */
  bizNo?: string;
  /** 渠道编码（精确匹配） */
  channelCode?: string;
  /** 会员 ID（精确匹配） */
  memberId?: number;
  /** 退款状态（精确匹配） */
  status?: PayRefundStatus;
  /** 是否回填原支付单 */
  needPayOrder?: boolean;
  /** 排序，形如 id__DESC；缺省后端按 id DESC */
  sort?: string[];
}

/** 退款单列表查询参数（不分页） */
export type PayRefundListQuery = {
  /** 最多返回条数（后端默认 200） */
  limitSize?: number;
} & Omit<PayRefundPageQuery, 'page' | 'pageSize' | 'sort'>;

/** 退款状态兜底字典（web-options 不可用时使用） */
export const PAY_REFUND_STATUS_OPTIONS: WebOption[] = [
  { code: 'INIT', name: '待退款' },
  { code: 'REFUNDING', name: '退款中' },
  { code: 'SUCCESS', name: '退款成功' },
  { code: 'FAILED', name: '退款失败' },
  { code: 'CLOSED', name: '已关闭' },
];

/** 退款单特性兜底字典 */
export const PAY_REFUND_FEATURE_OPTIONS: WebOption[] = [
  { code: 'RECONCILED', name: '已对账' },
];

/** 退款单 web-options 原始请求 */
async function payRefundWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 退款单字典（web-options 缓存，含内置兜底） */
export function getPayRefundWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, payRefundWebOptionsApi).catch(() => ({
    statuses: PAY_REFUND_STATUS_OPTIONS,
    features: PAY_REFUND_FEATURE_OPTIONS,
  }));
}

/** 退款状态下拉选项 */
export function getPayRefundStatusOptions(): Promise<WebOption[]> {
  return getPayRefundWebOptions()
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : PAY_REFUND_STATUS_OPTIONS,
    )
    .catch(() => PAY_REFUND_STATUS_OPTIONS);
}

/** 分页查询退款单 */
export async function getPayRefundPageApi(params: PayRefundPageQuery) {
  return requestClient.post<PageResult<PayRefundDTO>>(
    '/ecs/pay/refund/page',
    params,
  );
}

/** 退款单列表（不分页，支付单详情按 payOrderId 查关联退款单） */
export async function getPayRefundListApi(params?: PayRefundListQuery) {
  return requestClient.post<PayRefundDTO[]>(
    '/ecs/pay/refund/list',
    params ?? {},
  );
}

/** 退款单详情 */
export async function getPayRefundDetailApi(id: number) {
  return requestClient.post<PayRefundDTO>('/ecs/pay/refund/detail', {
    id,
    needPayOrder: true,
  });
}
