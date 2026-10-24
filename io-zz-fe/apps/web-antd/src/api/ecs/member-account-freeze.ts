// 会员账户冻结记录模块接口（只读）
// 对接 ecs-server /member/account/freeze/**
// 约定：POST + JSON body；冻结记录无 upsert（写入仅由账户交易的冻结/取消冻结/扣减处理器产生）；
// 冻结 -> 扣减（SUCCESS）/ 取消（CANCELED）两态终结。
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
const OPTIONS_PATH = '/ecs/member/account/freeze/web-options';

/** 冻结状态（对应后端 MemberAccountFreeze.Status） */
export type MemberAccountFreezeStatus = 'CANCELED' | 'FREEZING' | 'SUCCESS';

/** 会员账户冻结记录实体（只读） */
export interface MemberAccountFreezeDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 账户ID */
  accountId?: number;
  /** 冻结单号（唯一） */
  freezeNo?: string;
  /** 关联交易流水号 */
  transNo?: string;
  /** 业务类型（开放字符串，同 MemberAccountTrans.bizType） */
  bizType?: string;
  /** 业务单号（同一账户同一 bizType + bizNo 只允许一条冻结中记录） */
  bizNo?: string;
  /** 冻结金额 */
  amount?: number;
  /** 冻结状态 */
  status?: MemberAccountFreezeStatus;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
  /** 冻结/操作时间 */
  transTime?: string;
}

/** 冻结记录分页查询参数 */
export interface MemberAccountFreezePageQuery extends PageParams {
  /** 会员ID */
  memberId?: number;
  /** 账户ID */
  accountId?: number;
  /** 冻结单号（精确匹配） */
  freezeNo?: string;
  /** 业务单号（精确匹配） */
  bizNo?: string;
  /** 业务类型（精确匹配） */
  bizType?: string;
  /** 冻结状态 */
  status?: MemberAccountFreezeStatus;
}

/** 冻结记录字典（web-options） */
async function memberAccountFreezeWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberAccountFreezePageApi(params: MemberAccountFreezePageQuery) {
  return requestClient.post<PageResult<MemberAccountFreezeDTO>>(
    '/ecs/member/account/freeze/page',
    params,
  );
}

/** 冻结状态下拉选项 */
export function getMemberAccountFreezeStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberAccountFreezeWebOptionsApi)
    .then((groups) => groups.statuses ?? [])
    .catch(() => []);
}
