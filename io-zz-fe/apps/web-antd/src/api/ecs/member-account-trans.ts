// 会员账户流水模块接口（只追加不修改，只读）
// 对接 ecs-server /member/account/trans/**
// 约定：POST + JSON body；流水无 upsert（append-only），交易由 member-account 的 process 产生。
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
const OPTIONS_PATH = '/ecs/member/account/trans/web-options';

/** 交易方向（对应后端 MemberAccountTrans.Direction） */
export type MemberAccountTransDirection = 'IN' | 'OUT';

/** 会员账户流水实体（只读） */
export interface MemberAccountTransDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 账户ID */
  accountId?: number;
  /** 交易流水号（唯一） */
  transNo?: string;
  /** 业务类型（开放字符串，与积分规则解耦） */
  bizType?: string;
  /** 业务单号 */
  bizNo?: string;
  /** 交易方向：IN-进项 / OUT-出项 */
  direction?: MemberAccountTransDirection;
  /** 交易金额（恒为正数，方向由 direction 表达） */
  amount?: number;
  /** 交易前金额快照 */
  beforeSnapshot?: MemberAccountAmountSnapshot;
  /** 交易后金额快照 */
  afterSnapshot?: MemberAccountAmountSnapshot;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
  /** 交易时间 */
  transTime?: string;
}

/** 账户金额快照（对应后端 MemberAccountTrans.AmountSnapshot，JSON 列） */
export interface MemberAccountAmountSnapshot {
  total?: number;
  available?: number;
  frozen?: number;
  cumulative?: number;
}

/** 账户流水分页查询参数 */
export interface MemberAccountTransPageQuery extends PageParams {
  /** 会员ID */
  memberId?: number;
  /** 账户ID */
  accountId?: number;
  /** 交易流水号（精确匹配） */
  transNo?: string;
  /** 业务单号（精确匹配） */
  bizNo?: string;
  /** 业务类型（精确匹配） */
  bizType?: string;
  /** 交易方向 */
  direction?: MemberAccountTransDirection;
}

/** 账户流水列表查询参数（不分页，后端默认 limit 200） */
export interface MemberAccountTransListQuery {
  /** 批量ID */
  ids?: number[];
  /** 会员ID */
  memberId?: number;
  /** 账户ID */
  accountId?: number;
  /** 交易流水号（精确匹配） */
  transNo?: string;
  /** 业务单号（精确匹配） */
  bizNo?: string;
  /** 业务类型（精确匹配） */
  bizType?: string;
  /** 交易方向 */
  direction?: MemberAccountTransDirection;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 账户流水字典（web-options） */
async function memberAccountTransWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberAccountTransPageApi(params: MemberAccountTransPageQuery) {
  return requestClient.post<PageResult<MemberAccountTransDTO>>(
    '/ecs/member/account/trans/page',
    params,
  );
}

/** 列表查询（不分页，用于反查） */
export async function getMemberAccountTransListApi(params: MemberAccountTransListQuery) {
  return requestClient.post<MemberAccountTransDTO[]>('/ecs/member/account/trans/list', params);
}

/** 详情 */
export async function getMemberAccountTransDetailApi(id: number) {
  return requestClient.post<MemberAccountTransDTO>('/ecs/member/account/trans/detail', { id });
}

/** 交易方向下拉选项 */
export function getMemberAccountTransDirectionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAccountTransWebOptionsApi)
    .then((groups) => groups.directions ?? [])
    .catch(() => []);
}
