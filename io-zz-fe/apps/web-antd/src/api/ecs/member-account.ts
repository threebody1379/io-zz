// 会员账户模块接口（积分账户 / 余额账户）
// 对接 ecs-server /member/account/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 金额只能通过账户交易（process）变更，upsert 不允许直接改金额；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）。
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/member/account/web-options';

/** 账户类型（对应后端 MemberAccount.Type） */
export type MemberAccountType = 'BALANCE' | 'POINTS';

/**
 * 账户类型单位（对应后端 MemberAccount.Type#unit）
 * 金额展示统一按账户类型拼接单位，积分不带小数、余额保留 2 位
 */
export const MEMBER_ACCOUNT_TYPE_UNIT: Record<MemberAccountType, string> = {
  BALANCE: '元',
  POINTS: '个',
};

/**
 * 账户金额格式化：按类型拼接单位（余额保留 2 位小数，积分取整）
 * @param amount 金额，为空返回 '-'
 * @param type 账户类型，为空只返回数值
 */
export function formatMemberAccountAmount(
  amount?: number,
  type?: MemberAccountType,
): string {
  if (amount === undefined || amount === null) return '-';
  if (!type) return String(amount);
  const unit = MEMBER_ACCOUNT_TYPE_UNIT[type];
  if (!unit) return String(amount);
  const value = type === 'BALANCE' ? amount.toFixed(2) : String(amount);
  return `${value} ${unit}`;
}

/** 账户交易动作（对应后端 MemberAccountProcessor.Action） */
export type MemberAccountAction = 'ADD' | 'CANCEL_FREEZE' | 'FREEZE' | 'SUBTRACT';

/** 会员账户实体 */
export interface MemberAccountDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 账户类型：POINTS-积分账户 / BALANCE-余额账户 */
  type?: MemberAccountType;
  /** 账户名称 */
  name?: string;
  /** 总金额（= 可用金额 + 冻结金额） */
  totalAmount?: number;
  /** 冻结金额 */
  frozenAmount?: number;
  /** 可用金额 */
  availableAmount?: number;
  /** 累计入账金额（只增不减，扣减不冲减） */
  cumulativeAmount?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 会员账户分页查询参数 */
export interface MemberAccountPageQuery extends PageParams {
  /** 会员ID */
  memberId?: number;
  /** 账户类型 */
  type?: MemberAccountType;
  /** 状态 */
  status?: EnableStatus;
}

/** 会员账户列表查询参数（不分页，后端默认 limit 200） */
export interface MemberAccountListQuery {
  /** 批量ID */
  ids?: number[];
  /** 会员ID */
  memberId?: number;
  /** 账户类型 */
  type?: MemberAccountType;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 会员账户新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MemberAccountUpsertParams extends BaseUpsertParams {
  memberId: number;
  type: MemberAccountType;
  name?: string;
  status?: EnableStatus;
}

/** 账户交易参数（单笔；accountId 与 memberId + accountType 二选一，accountId 优先） */
export interface MemberAccountProcessParams {
  /** 账户ID */
  accountId?: number;
  /** 会员ID（accountId 为空时必填） */
  memberId?: number;
  /** 账户类型（accountId 为空时必填） */
  accountType?: MemberAccountType;
  /** 交易动作 */
  action: MemberAccountAction;
  /** 业务类型（开放字符串） */
  bizType?: string;
  /** 业务单号（同一账户同一 bizType + bizNo 幂等） */
  bizNo?: string;
  /** 交易金额（恒为正数） */
  amount: number;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
}

/** 账户交易结果 */
export interface MemberAccountProcessResult {
  transNo?: string;
  accountId?: number;
  accountType?: MemberAccountType;
  context?: unknown;
  success?: boolean;
}

/** 会员账户字典（web-options） */
async function memberAccountWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberAccountPageApi(params: MemberAccountPageQuery) {
  return requestClient.post<PageResult<MemberAccountDTO>>('/ecs/member/account/page', params);
}

/** 列表查询（不分页，用于下拉反查） */
export async function getMemberAccountListApi(params: MemberAccountListQuery) {
  return requestClient.post<MemberAccountDTO[]>('/ecs/member/account/list', params);
}

/** 详情 */
export async function getMemberAccountDetailApi(id: number) {
  return requestClient.post<MemberAccountDTO>('/ecs/member/account/detail', { id });
}

/** 新增/修改（幂等 upsert；不允许直接改金额） */
export async function upsertMemberAccountApi(params: MemberAccountUpsertParams) {
  return requestClient.post<{ account: MemberAccountDTO }>('/ecs/member/account/upsert', params);
}

/** 账户交易（增加 / 冻结 / 取消冻结 / 扣减） */
export async function processMemberAccountApi(params: MemberAccountProcessParams) {
  return requestClient.post<MemberAccountProcessResult>('/ecs/member/account/process', params);
}

/** 账户类型下拉选项 */
export function getMemberAccountTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAccountWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberAccountStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAccountWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 交易动作下拉选项 */
export function getMemberAccountActionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAccountWebOptionsApi)
    .then((groups) => groups.actions ?? [])
    .catch(() => []);
}
