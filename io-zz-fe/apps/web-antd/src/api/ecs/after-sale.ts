// 售后中心（order/after-sale）模块接口
// 对接 ecs-server /ecs/order/after-sale/**（网关前缀 /ecs，后端 @RequestMapping("/order/after-sale")）
// 约定：POST + JSON body；查询 page/list/detail/stat，所有写操作统一 /process 按 action 分发
// 状态一律由动作推进，前端不传 status / 审核 / 退款回写字段（后端按动作与状态机准入写入）
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/order/after-sale/web-options';

/** 售后类型（对应后端 OrderAfterSale.Type） */
export type AfterSaleType = 'CANCEL' | 'EXCHANGE' | 'REFUND' | 'RETURN_REFUND';

/** 售后状态（对应后端 OrderAfterSale.Status） */
export type AfterSaleStatus =
  | 'APPLYING'
  | 'APPROVED'
  | 'CLOSED'
  | 'COMPLETED'
  | 'EXCHANGING'
  | 'REFUNDING'
  | 'REJECTED'
  | 'RETURNED'
  | 'WAITING_RETURN';

/** 申请原因类型（对应后端 OrderAfterSale.ReasonType） */
export type AfterSaleReasonType =
  | 'LOGISTICS'
  | 'NOT_WANT'
  | 'OTHER'
  | 'QUALITY'
  | 'SIZE'
  | 'WRONG_DAMAGED';

/** 售后动作（对应后端 OrderAfterSaleProcessor.Action） */
export type AfterSaleAction =
  | 'APPLY'
  | 'APPROVE'
  | 'CLOSE'
  | 'EXCHANGE_SEND'
  | 'REFUND'
  | 'REJECT'
  | 'RETURN'
  | 'RETURNED'
  | 'WAITING_RETURN';

/** 售后特性位（对应后端 OrderAfterSale.Feature） */
export type AfterSaleFeature = 'ABNORMAL';

/** 售后明细（order_after_sale_item，申请时的商品快照） */
export interface AfterSaleItemDTO extends BaseDTO {
  /** 所属售后单ID */
  afterSaleId?: number;
  /** 所属售后单号 */
  afterSaleNo?: string;
  /** 关联订单ID */
  orderId?: number;
  /** 关联订单号 */
  orderNo?: string;
  /** 关联订单明细ID（order_item.id，建单必填） */
  orderItemId?: number;
  /** 商品SKU ID */
  skuId?: number;
  /** 商品SPU ID */
  spuId?: number;
  /** 商品名称（快照） */
  productName?: string;
  /** SKU 编码（快照） */
  skuCode?: string;
  /** 商品图片（快照） */
  image?: string;
  /** 规格描述（快照） */
  spec?: string;
  /** 单价（快照） */
  price?: number;
  /** 申请售后数量（<= 原订单行数量） */
  quantity?: number;
  /** 本行退款金额（仅退款 / 退货退款有值；换货为 0） */
  refundAmount?: number;
  /** 换货目标 SKU ID（为空表示本行只退不换） */
  exchangeSkuId?: number;
  /** 换货目标数量 */
  exchangeQuantity?: number;
  /** 备注 */
  remark?: string;
}

/** 售后单（order_after_sale） */
export interface AfterSaleDTO extends BaseDTO {
  /** 售后单号（后端生成，创建后不可变） */
  afterSaleNo?: string;
  /** 关联订单ID */
  orderId?: number;
  /** 关联订单号 */
  orderNo?: string;
  /** 会员ID */
  memberId?: number;
  /** 商户ID */
  merchantId?: number;
  /** 门店ID */
  storeId?: number;
  /** 售后类型 */
  type?: AfterSaleType;
  /** 售后状态 */
  status?: AfterSaleStatus;
  /** 申请原因类型 */
  reasonType?: AfterSaleReasonType;
  /** 申请原因描述 */
  reason?: string;
  /** 凭证图片 */
  images?: string[];
  /** 申请件数（按明细汇总） */
  applyQuantity?: number;
  /** 申请退款金额（按明细汇总） */
  refundAmount?: number;
  /** 实际退款金额（退款成功后回写累计值） */
  actualRefundAmount?: number;
  /** 原支付单号 */
  payNo?: string;
  /** 退款单号（退款成功后回写） */
  refundNo?: string;
  /** 退回物流公司 */
  returnLogisticsCompany?: string;
  /** 退回物流单号 */
  returnLogisticsNo?: string;
  /** 买家寄回时间 */
  returnTime?: string;
  /** 换货发出物流公司 */
  exchangeLogisticsCompany?: string;
  /** 换货发出物流单号 */
  exchangeLogisticsNo?: string;
  /** 换货发出时间 */
  exchangeSendTime?: string;
  /** 换货产生的新订单号（0 元免支付单） */
  exchangeOrderNo?: string;
  /** 审核时间 */
  auditTime?: string;
  /** 审核人ID */
  auditorId?: number;
  /** 审核人 */
  auditor?: string;
  /** 审核备注 / 拒绝原因 */
  auditRemark?: string;
  /** 撤销原因 */
  cancelReason?: string;
  /** 备注 */
  remark?: string;
  /** 申请时间 */
  applyTime?: string;
  /** 完成时间 */
  finishTime?: string;
  /** 关闭时间 */
  closeTime?: string;
  /** 所属组织ID */
  orgId?: number;
  /** 所属组织名称 */
  orgName?: string;
  /** 已启用特性 */
  features?: AfterSaleFeature[];
  /** 售后明细（detail / needItems=true 时回填） */
  items?: AfterSaleItemDTO[];
}

/** 售后分页/列表查询参数（对应后端 OrderAfterSaleService.ListReq / PageReq） */
export interface AfterSalePageQuery extends PageParams {
  /** 售后单ID（精确） */
  id?: number;
  /** 售后单ID集合 */
  ids?: number[];
  /** 售后单号（精确） */
  afterSaleNo?: string;
  /** 售后单号（模糊） */
  afterSaleNoLike?: string;
  /** 关联订单ID */
  orderId?: number;
  /** 关联订单号 */
  orderNo?: string;
  /** 会员ID */
  memberId?: number;
  /** 商户ID */
  merchantId?: number;
  /** 门店ID */
  storeId?: number;
  /** 售后类型 */
  type?: AfterSaleType;
  /** 售后类型集合 */
  types?: AfterSaleType[];
  /** 售后状态 */
  status?: AfterSaleStatus;
  /** 售后状态集合 */
  statuses?: AfterSaleStatus[];
  /** 原因类型 */
  reasonType?: AfterSaleReasonType;
  /** 申请时间起（ISO 时间串） */
  applyTimeFrom?: string;
  /** 申请时间止（ISO 时间串） */
  applyTimeTo?: string;
  /** 是否回填售后明细 */
  needItems?: boolean;
  /** 最多返回条数 */
  limitSize?: number;
}

/** 售后列表查询参数（不分页） */
export type AfterSaleListQuery = Omit<AfterSalePageQuery, 'page' | 'pageSize'>;

/**
 * 售后动作请求（对应后端 OrderAfterSaleController#process）。
 * 请求体即动作参数：action + id/afterSaleNo + 各动作自己的字段平铺在 body 顶层，
 * 由对应处理器自行解析，未识别字段忽略。
 */
export interface AfterSaleProcessParams {
  /** 动作（必填） */
  action: AfterSaleAction;
  /** 售后单ID（与 afterSaleNo 二选一；APPLY 建单不传） */
  id?: number;
  /** 售后单号（与 id 二选一） */
  afterSaleNo?: string;
  /** 其余动作参数（orderId / type / items / reason / auditRemark / cancelReason / 物流字段等） */
  [key: string]: unknown;
}

/** 售后动作返回（对应后端 OrderAfterSaleProcessor.ProcessResult） */
export interface AfterSaleProcessResult {
  success: boolean;
  msg?: string;
  /** 动作执行后的售后单 */
  afterSale?: AfterSaleDTO;
  /** 动作额外数据（退款返回 refundAmount / bizNo，换货发货返回 exchangeOrderNo） */
  data?: Record<string, unknown>;
}

/** 售后类型兜底字典（CANCEL 由订单取消动作自动生成，不支持手工申请） */
export const AFTER_SALE_TYPE_OPTIONS: WebOption[] = [
  { code: 'CANCEL', name: '取消订单' },
  { code: 'REFUND', name: '仅退款' },
  { code: 'RETURN_REFUND', name: '退货退款' },
  { code: 'EXCHANGE', name: '换货' },
];

/** 售后状态兜底字典 */
export const AFTER_SALE_STATUS_OPTIONS: WebOption[] = [
  { code: 'APPLYING', name: '待审核' },
  { code: 'APPROVED', name: '已同意' },
  { code: 'REJECTED', name: '已拒绝' },
  { code: 'WAITING_RETURN', name: '待寄回' },
  { code: 'RETURNED', name: '已寄回' },
  { code: 'REFUNDING', name: '退款中' },
  { code: 'EXCHANGING', name: '换货处理中' },
  { code: 'COMPLETED', name: '已完成' },
  { code: 'CLOSED', name: '已关闭' },
];

/** 申请原因类型兜底字典 */
export const AFTER_SALE_REASON_TYPE_OPTIONS: WebOption[] = [
  { code: 'NOT_WANT', name: '不想要了' },
  { code: 'QUALITY', name: '质量问题' },
  { code: 'WRONG_DAMAGED', name: '错发/漏发/破损' },
  { code: 'SIZE', name: '尺寸/规格不符' },
  { code: 'LOGISTICS', name: '物流问题' },
  { code: 'OTHER', name: '其它' },
];

/** 售后动作兜底字典 */
export const AFTER_SALE_ACTION_OPTIONS: WebOption[] = [
  { code: 'APPLY', name: '申请售后' },
  { code: 'APPROVE', name: '审核通过' },
  { code: 'REJECT', name: '审核拒绝' },
  { code: 'WAITING_RETURN', name: '要求寄回' },
  { code: 'RETURN', name: '登记寄回物流' },
  { code: 'RETURNED', name: '确认收到退货' },
  { code: 'REFUND', name: '发起退款' },
  { code: 'EXCHANGE_SEND', name: '换货发货' },
  { code: 'CLOSE', name: '撤销售后' },
];

/** 售后特性兜底字典 */
export const AFTER_SALE_FEATURE_OPTIONS: WebOption[] = [
  { code: 'ABNORMAL', name: '异常单' },
];

/** web-options 原始请求 */
async function afterSaleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 售后字典（web-options 缓存，含内置兜底） */
export function getAfterSaleWebOptions(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, afterSaleWebOptionsApi).catch(() => ({
    types: AFTER_SALE_TYPE_OPTIONS,
    statuses: AFTER_SALE_STATUS_OPTIONS,
    reasonTypes: AFTER_SALE_REASON_TYPE_OPTIONS,
    features: AFTER_SALE_FEATURE_OPTIONS,
    actions: AFTER_SALE_ACTION_OPTIONS,
  }));
}

/** 分页查询售后单 */
export async function getAfterSalePageApi(params: AfterSalePageQuery) {
  return requestClient.post<PageResult<AfterSaleDTO>>(
    '/ecs/order/after-sale/page',
    params,
  );
}

/** 售后单列表（不分页） */
export async function getAfterSaleListApi(params?: AfterSaleListQuery) {
  return requestClient.post<AfterSaleDTO[]>(
    '/ecs/order/after-sale/list',
    params ?? {},
  );
}

/** 售后单详情（含明细） */
export async function getAfterSaleDetailApi(id: number) {
  return requestClient.post<AfterSaleDTO>('/ecs/order/after-sale/detail', {
    id,
  });
}

/** 售后动作统一入口（建单 / 审核 / 寄回 / 退款 / 换货发货 / 撤销） */
export async function processAfterSaleApi(params: AfterSaleProcessParams) {
  return requestClient.post<AfterSaleProcessResult>(
    '/ecs/order/after-sale/process',
    params,
  );
}
