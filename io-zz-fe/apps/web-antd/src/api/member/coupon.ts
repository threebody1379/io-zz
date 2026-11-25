// 会员优惠券模块接口（对接 member-server /member/coupon/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 券码 / 名称 / 类型 / config 快照由后端在发放时从模板固化，前端不传、不可改；
// 新增请走 /ship（校验发行量、每人限领与来源单号幂等），/use 为核销入口；
// 新增/编辑不传审计字段与操作人（由后端登录上下文注入，见 common.ts 审计字段规范）。
import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

import type { CouponTemplateDTO, CouponTemplateType } from './coupon-template';

/** 服务内路径前缀（网关 /member 前缀由请求层处理） */
const BASE_PATH = '/member/coupon';

/** web-options 缓存路径 */
const OPTIONS_PATH = `${BASE_PATH}/web-options`;

/** 券类型快照（对应后端 CouponTemplate.Type） */
export type CouponType = CouponTemplateType;

/** 发放来源（对应后端 MemberCoupon.Source） */
export type CouponSource =
  /** 活动赠送 */
  | 'ACTIVITY'
  /** 系统自动发放 */
  | 'AUTO'
  /** 补偿发放 */
  | 'COMPENSATE'
  /** 会员主动领取 */
  | 'CLAIM'
  /** 后台发放 */
  | 'MANUAL';

/** 券状态（对应后端 MemberCoupon.Status） */
export type CouponStatus =
  /** 可用 */
  | 'AVAILABLE'
  /** 已作废 */
  | 'CANCELED'
  /** 已过期 */
  | 'EXPIRED'
  /** 已冻结 */
  | 'FROZEN'
  /** 已使用 */
  | 'USED';

/** 会员券变更日志（member_log，append-only；仅 needLogs=true 时装配） */
export interface MemberCouponLog {
  /** 操作类型：CREATE / UPDATE / STATUS_CHANGE / USE / DELETE */
  action?: string;
  /** 日志摘要 */
  content?: string;
  /** 创建人 */
  creator?: string;
  /** 创建时间 */
  createTime?: string;
  /** 变更前状态 */
  fromStatus?: string;
  /** 主键ID（时间线排序用） */
  id: number;
  /** 日志时间 */
  logTime?: string;
  /** 业务编码（券码） */
  refNo?: string;
  /** 变更后状态 */
  toStatus?: string;
}

/** 会员优惠券实例（member_coupon） */
export interface MemberCouponDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 优惠券模板ID */
  templateId?: number;
  /** 券码（后端生成，核销凭证） */
  code?: string;
  /** 券名称快照 */
  name?: string;
  /** 券类型快照 */
  type?: CouponType;
  /** 券配置快照（模板后续变更不追溯） */
  config?: null | Record<string, unknown>;
  /** 发放来源 */
  source?: CouponSource;
  /** 来源单号（发放幂等与追溯） */
  sourceNo?: string;
  /** 券状态 */
  status?: CouponStatus;
  /** 生效时间 */
  effectiveTime?: string;
  /** 失效时间（空表示长期有效） */
  expireTime?: string;
  /** 发放时间 */
  grantTime?: string;
  /** 核销时间 */
  useTime?: string;
  /** 核销关联订单号 */
  orderNo?: string;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
  /** 关联模板（needTemplate=true 时装配） */
  template?: CouponTemplateDTO;
  /** 变更日志（needLogs=true 时装配，按日志 ID 升序） */
  logs?: MemberCouponLog[];
}

/** 会员优惠券分页查询参数 */
export interface MemberCouponPageQuery extends PageParams {
  /** 会员ID（精确匹配） */
  memberId?: number;
  /** 模板ID */
  templateId?: number;
  /** 券码（精确匹配） */
  code?: string;
  /** 券类型快照 */
  type?: CouponType;
  /** 发放来源 */
  source?: CouponSource;
  /** 来源单号 */
  sourceNo?: string;
  /** 券状态 */
  status?: CouponStatus;
  /** 核销关联订单号 */
  orderNo?: string;
  /** 是否装配关联模板 */
  needTemplate?: boolean;
  /** 是否装配变更日志 */
  needLogs?: boolean;
  /** 排序项（如 id__DESC） */
  sort?: string[];
}

/** 会员优惠券列表查询参数（不分页，后端默认 limit 200） */
export interface MemberCouponListQuery {
  /** 批量ID */
  ids?: number[];
  /** 会员ID */
  memberId?: number;
  /** 批量会员ID */
  memberIds?: number[];
  /** 模板ID */
  templateId?: number;
  /** 券码（精确匹配） */
  code?: string;
  /** 券类型快照 */
  type?: CouponType;
  /** 发放来源 */
  source?: CouponSource;
  /** 来源单号 */
  sourceNo?: string;
  /** 券状态 */
  status?: CouponStatus;
  /** 核销关联订单号 */
  orderNo?: string;
  /** 是否装配关联模板 */
  needTemplate?: boolean;
  /** 是否装配变更日志 */
  needLogs?: boolean;
  /** 返回条数上限 */
  limitSize?: number;
}

/**
 * 会员券修改参数（新增请走 ship）
 * @description 券码/会员/模板/快照/发放时间均为发放时固化，不允许修改；
 * 清空 expireTime/summary/remark 需通过 updateNullFields 显式声明。
 */
export interface MemberCouponUpsertParams extends BaseUpsertParams {
  status?: CouponStatus;
  /** ISO 时间字符串：yyyy-MM-ddTHH:mm:ss */
  expireTime?: string;
  summary?: string;
  remark?: string;
  updateNullFields?: string[];
}

/** 按模板发放优惠券请求 */
export interface MemberCouponShipParams {
  /** 接收优惠券的会员ID */
  memberId: number;
  /** 优惠券模板ID（仅启用的模板可发放） */
  templateId: number;
  /** 发放来源（默认后台发放） */
  source?: CouponSource;
  /** 来源单号：相同会员+模板+单号重复发放幂等返回已有券 */
  sourceNo?: string;
  /** ISO 时间字符串，留空取当前时间 */
  grantTime?: string;
  summary?: string;
  remark?: string;
}

/** 券码核销请求：bizNo 为调用方生成的幂等单号，orderNo 为关联订单号 */
export interface MemberCouponUseParams {
  /** 核销业务单号（必填、唯一；重复提交幂等返回首次结果） */
  bizNo: string;
  /** 券实例ID（与 code 二选一，ID 优先） */
  couponId?: number;
  /** 券码（核销凭证码） */
  code?: string;
  /** 核销关联订单号（必填） */
  orderNo: string;
  summary?: string;
  remark?: string;
}

/** 发放 / 核销结果 */
export interface MemberCouponProcessResult {
  success: boolean;
  /** 幂等命中时的提示 */
  msg?: string;
  coupon?: MemberCouponDTO;
}

/** 券统计指标 */
export interface MemberCouponStatItem {
  alias?: string;
  distinct?: boolean;
  field: string;
  statType: string;
}

/** 券统计请求（过滤条件与列表一致） */
export interface MemberCouponStatQuery {
  memberId?: number;
  templateId?: number;
  code?: string;
  type?: CouponType;
  source?: CouponSource;
  status?: CouponStatus;
  orderNo?: string;
  stat: {
    groupByFields?: StatGroupField[];
    items: MemberCouponStatItem[];
    limit?: number;
  };
}

/** 券统计结果行 */
export interface MemberCouponStatRow {
  memberId?: number;
  status?: CouponStatus;
  [key: string]: unknown;
}

/** 券字典（web-options） */
async function memberCouponWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberCouponPageApi(params: MemberCouponPageQuery) {
  return requestClient.post<PageResult<MemberCouponDTO>>(
    `${BASE_PATH}/page`,
    params,
  );
}

/** 列表查询（不分页，用于反查） */
export async function getMemberCouponListApi(
  params: MemberCouponListQuery = {},
) {
  return requestClient.post<MemberCouponDTO[]>(`${BASE_PATH}/list`, params);
}

/** 详情（默认装配模板与变更日志） */
export async function getMemberCouponDetailApi(
  id: number,
  needTemplate = true,
  needLogs = true,
) {
  return requestClient.post<MemberCouponDTO>(`${BASE_PATH}/detail`, {
    id,
    needTemplate,
    needLogs,
  });
}

/** 修改券（状态 / 失效时间 / 摘要备注；新增走 ship） */
export async function upsertMemberCouponApi(params: MemberCouponUpsertParams) {
  return requestClient.post<{ coupon: MemberCouponDTO }>(
    `${BASE_PATH}/upsert`,
    params,
  );
}

/** 按模板发放优惠券（校验发行量 / 限领 / 来源单号幂等） */
export async function shipMemberCouponApi(params: MemberCouponShipParams) {
  return requestClient.post<MemberCouponProcessResult>(
    `${BASE_PATH}/ship`,
    params,
  );
}

/** 核销券码（bizNo 幂等，orderNo 必填） */
export async function useMemberCouponApi(params: MemberCouponUseParams) {
  return requestClient.post<MemberCouponProcessResult>(
    `${BASE_PATH}/use`,
    params,
  );
}

/** 券统计（分组聚合），返回行数组 */
export async function getMemberCouponStatApi(params: MemberCouponStatQuery) {
  return requestClient.post<MemberCouponStatRow[]>(`${BASE_PATH}/stat`, params);
}

/** 发放来源选项 */
export function getCouponSourceOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberCouponWebOptionsApi)
    .then((groups) => groups.sources ?? [])
    .catch(() => []);
}

/** 券状态选项 */
export function getCouponStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberCouponWebOptionsApi)
    .then((groups) => groups.statuses ?? [])
    .catch(() => []);
}

/** 券类型选项（与模板类型一致） */
export function getCouponTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberCouponWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}
