// 会员权益凭证接口（对接 ecs-server /member/benefit/**）
// 线下服务次数权益的核销码即 member_benefit.code；核销发生在权益域，不回写订单履约状态。
import { requestClient } from '#/api/request';

/** 权益核销请求：bizNo 为调用方生成的幂等单号 */
export interface MemberBenefitUseParams {
  /** 核销业务单号（必填、唯一；重复提交同一单号幂等返回，不重复扣次数） */
  bizNo: string;
  /** 权益实例ID（与 code 二选一，ID 优先） */
  benefitId?: number;
  /** 权益实例编码（核销凭证码） */
  code?: string;
  /** 本次核销次数（默认 1 次） */
  count?: number;
  /** 核销门店ID */
  storeId?: number;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
}

/** 权益核销结果 */
export interface MemberBenefitUseResult {
  success: boolean;
  /** 幂等命中时返回「已处理」提示 */
  msg?: string;
  /** 核销后的权益实例 */
  benefit?: Record<string, unknown>;
}

/** 核销权益凭证（POST /member/benefit/use），操作人由登录上下文注入 */
export async function useMemberBenefitApi(params: MemberBenefitUseParams) {
  return requestClient.post<MemberBenefitUseResult>(
    '/ecs/member/benefit/use',
    params,
  );
}
