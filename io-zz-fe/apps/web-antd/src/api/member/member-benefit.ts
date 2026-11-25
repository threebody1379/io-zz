// 会员权益模块接口（对接 member-server /member/benefit/** 与 /member/benefit/rule/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 权益实例编码（code）与规则编码（code）均由后端自动生成，前端不传、不可改；
// 发放时后端把规则的名称/类型/配置做快照写入权益实例，后续改规则不影响已发放权益；
// 规则参数全部走 config JSON（结构由 type 决定，字段元数据见规则 web-options 的 types[].ext.fields）；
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

/** 权益 web-options 缓存路径 */
const OPTIONS_PATH = '/member/benefit/web-options';

/** 权益规则 web-options 缓存路径 */
const RULE_OPTIONS_PATH = '/member/benefit/rule/web-options';

/** 权益类型（对应后端 MemberBenefitRule.Type） */
export type MemberBenefitType = 'OFFLINE_SERVICE';

/** 权益发放方式（对应后端 MemberBenefitRule.GrantType） */
export type MemberBenefitGrantType = 'AUTO' | 'MANUAL';

/** 权益状态（对应后端 MemberBenefit.Status） */
export type MemberBenefitStatus =
  /** 可用 */
  | 'AVAILABLE'
  /** 已作废 */
  | 'CANCELED'
  /** 次数用尽 */
  | 'EXHAUSTED'
  /** 已过期 */
  | 'EXPIRED'
  /** 已冻结 */
  | 'FROZEN';

/** 权益发放来源（对应后端 MemberBenefit.Source） */
export type MemberBenefitSource =
  /** 活动赠送 */
  | 'ACTIVITY'
  /** 系统自动发放 */
  | 'AUTO'
  /** 补偿发放 */
  | 'COMPENSATE'
  /** 手动发放 */
  | 'MANUAL';

/** 规则配置字段元数据（web-options types[].ext.fields 项，后端反射配置类生成） */
export interface MemberBenefitConfigField {
  /** 字段名（config JSON 的键） */
  name: string;
  /** 字段类型（简单类名，如 String / Long） */
  type: string;
  /** 枚举可选值（type 为枚举时有值） */
  values?: string[];
}

/** 规则类型选项扩展信息（web-options types[].ext） */
export interface MemberBenefitRuleTypeExt {
  /** 配置类名（后端反射生成，仅说明用） */
  configClass?: string;
  /** 配置字段元数据（前端按类型动态渲染配置表单） */
  fields?: MemberBenefitConfigField[];
}

/** 权益规则实体（member_benefit_rule） */
export interface MemberBenefitRuleDTO extends BaseDTO {
  /** 规则编码（唯一，新增时由后端自动生成） */
  code?: string;
  /** 规则名称 */
  name?: string;
  /** 权益类型 */
  type?: MemberBenefitType;
  /** 发放方式 */
  grantType?: MemberBenefitGrantType;
  /** 规则说明 */
  description?: string;
  /** 规则配置（结构由 type 决定） */
  config?: null | Record<string, unknown>;
  /** 发放后有效天数（0 或留空表示长期有效） */
  validDays?: number;
  /** 单个权益可使用次数上限（0 或留空表示不限次数） */
  useLimit?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 权益变更日志（member_log，append-only；仅 needLogs=true 时装配） */
export interface MemberBenefitLog {
  /** 操作类型：CREATE / UPDATE / STATUS_CHANGE / USE 等 */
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
  /** 业务编码（权益编码） */
  refNo?: string;
  /** 变更后状态 */
  toStatus?: string;
}

/** 会员权益实例（member_benefit） */
export interface MemberBenefitDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 权益规则ID */
  ruleId?: number;
  /** 权益编码（核销凭证码，发放时由后端生成） */
  code?: string;
  /** 权益名称快照 */
  name?: string;
  /** 权益类型快照（枚举名） */
  type?: MemberBenefitType;
  /** 权益配置快照 */
  config?: null | Record<string, unknown>;
  /** 发放来源 */
  source?: MemberBenefitSource;
  /** 来源单号（发放幂等键） */
  sourceNo?: string;
  /** 权益状态 */
  status?: MemberBenefitStatus;
  /** 可使用总次数（0 表示不限次数） */
  totalCount?: number;
  /** 已使用次数 */
  usedCount?: number;
  /** 生效时间 */
  effectiveTime?: string;
  /** 失效时间（空表示长期有效） */
  expireTime?: string;
  /** 发放时间 */
  grantTime?: string;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
  /** 关联权益规则（needRule=true 时返回） */
  rule?: MemberBenefitRuleDTO;
  /** 变更日志（needLogs=true 时返回，按日志 ID 升序） */
  logs?: MemberBenefitLog[];
}

/** 权益实例分页查询参数 */
export interface MemberBenefitPageQuery extends PageParams {
  /** 会员ID */
  memberId?: number;
  /** 权益规则ID */
  ruleId?: number;
  /** 权益编码（精确匹配） */
  code?: string;
  /** 权益类型快照 */
  type?: MemberBenefitType;
  /** 发放来源 */
  source?: MemberBenefitSource;
  /** 权益状态 */
  status?: MemberBenefitStatus;
  /** 是否装配关联权益规则 */
  needRule?: boolean;
}

/** 权益实例列表查询参数（不分页，后端默认 limit 200） */
export interface MemberBenefitListQuery {
  /** 批量ID */
  ids?: number[];
  /** 会员ID */
  memberId?: number;
  /** 会员ID集合 */
  memberIds?: number[];
  /** 权益规则ID */
  ruleId?: number;
  /** 权益规则ID集合 */
  ruleIds?: number[];
  /** 权益编码（精确匹配） */
  code?: string;
  /** 权益类型快照 */
  type?: MemberBenefitType;
  /** 发放来源 */
  source?: MemberBenefitSource;
  /** 来源单号 */
  sourceNo?: string;
  /** 权益状态 */
  status?: MemberBenefitStatus;
  /** 是否装配关联权益规则 */
  needRule?: boolean;
  /** 是否装配变更日志 */
  needLogs?: boolean;
  /** 返回条数上限 */
  limitSize?: number;
}

/**
 * 权益实例新增/修改参数（后端 UpsertReq 为扁平结构）
 * @description 新增（发放）时只传 memberId + ruleId，其余字段后端按规则快照补默认值；
 * 修改时只允许状态/次数/失效时间等可变字段（memberId/ruleId/code 及快照不可改）。
 */
export interface MemberBenefitUpsertParams extends BaseUpsertParams {
  /** 会员ID（仅新增时生效） */
  memberId?: number;
  /** 权益规则ID（仅新增时生效） */
  ruleId?: number;
  /** 发放来源（仅新增时生效） */
  source?: MemberBenefitSource;
  /** 来源单号（仅新增时生效，发放幂等键） */
  sourceNo?: string;
  /** 权益状态 */
  status?: MemberBenefitStatus;
  /** 可使用总次数（0 表示不限次数） */
  totalCount?: number;
  /** 已使用次数 */
  usedCount?: number;
  /** 生效时间（仅新增时生效，留空取发放时间） */
  effectiveTime?: string;
  /** 失效时间 */
  expireTime?: string;
  /** 发放时间（仅新增时生效，留空取当前时间） */
  grantTime?: string;
  /** 摘要 */
  summary?: string;
  /** 备注 */
  remark?: string;
  /** 需要显式置空的字段（Java 属性名，如 expireTime） */
  updateNullFields?: string[];
}

/** 权益规则分页查询参数 */
export interface MemberBenefitRulePageQuery extends PageParams {
  /** 规则编码（精确匹配） */
  code?: string;
  /** 规则名称（模糊匹配） */
  nameLike?: string;
  /** 权益类型 */
  type?: MemberBenefitType;
  /** 发放方式 */
  grantType?: MemberBenefitGrantType;
  /** 状态 */
  status?: EnableStatus;
}

/** 权益规则列表查询参数（不分页，下拉反查用） */
export interface MemberBenefitRuleListQuery {
  /** 批量ID */
  ids?: number[];
  /** 规则编码（精确匹配） */
  code?: string;
  /** 权益类型 */
  type?: MemberBenefitType;
  /** 发放方式 */
  grantType?: MemberBenefitGrantType;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 权益规则新增/修改参数（仅业务字段 + 可选 id；code 由后端生成） */
export interface MemberBenefitRuleUpsertParams extends BaseUpsertParams {
  name: string;
  type: MemberBenefitType;
  grantType: MemberBenefitGrantType;
  /** 规则说明 */
  description?: string;
  /** 规则配置（按 type 传对应结构，字段见 web-options 的 types[].ext.fields） */
  config: Record<string, unknown>;
  /** 发放后有效天数（0 或留空表示长期有效） */
  validDays?: number;
  /** 单个权益可使用次数上限（0 或留空表示不限次数） */
  useLimit?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 需要显式置空的字段（如 description / validDays） */
  updateNullFields?: string[];
}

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
  benefit?: MemberBenefitDTO;
}

/** 权益字典（web-options） */
async function memberBenefitWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 权益规则字典（web-options） */
async function memberBenefitRuleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(RULE_OPTIONS_PATH);
}

/** 权益实例分页查询 */
export async function getMemberBenefitPageApi(params: MemberBenefitPageQuery) {
  return requestClient.post<PageResult<MemberBenefitDTO>>('/member/benefit/page', params);
}

/** 权益实例列表查询（不分页，用于反查） */
export async function getMemberBenefitListApi(params: MemberBenefitListQuery) {
  return requestClient.post<MemberBenefitDTO[]>('/member/benefit/list', params);
}

/** 权益实例详情（默认装配关联规则与变更日志） */
export async function getMemberBenefitDetailApi(
  id: number,
  needRule = true,
  needLogs = true,
) {
  return requestClient.post<MemberBenefitDTO>('/member/benefit/detail', {
    id,
    needRule,
    needLogs,
  });
}

/** 权益发放/修改（幂等 upsert：带 id 更新、不带新增即发放） */
export async function upsertMemberBenefitApi(params: MemberBenefitUpsertParams) {
  return requestClient.post<{ benefit: MemberBenefitDTO }>(
    '/member/benefit/upsert',
    params,
  );
}

/** 核销权益凭证（POST /member/benefit/use），操作人由登录上下文注入 */
export async function useMemberBenefitApi(params: MemberBenefitUseParams) {
  return requestClient.post<MemberBenefitUseResult>('/member/benefit/use', params);
}

/** 权益规则分页查询 */
export async function getMemberBenefitRulePageApi(params: MemberBenefitRulePageQuery) {
  return requestClient.post<PageResult<MemberBenefitRuleDTO>>(
    '/member/benefit/rule/page',
    params,
  );
}

/** 权益规则列表查询（不分页，发放时选规则用） */
export async function getMemberBenefitRuleListApi(params: MemberBenefitRuleListQuery) {
  return requestClient.post<MemberBenefitRuleDTO[]>(
    '/member/benefit/rule/list',
    params,
  );
}

/** 权益规则详情 */
export async function getMemberBenefitRuleDetailApi(id: number) {
  return requestClient.post<MemberBenefitRuleDTO>('/member/benefit/rule/detail', {
    id,
  });
}

/** 权益规则新增/修改（幂等 upsert；不传 code） */
export async function upsertMemberBenefitRuleApi(params: MemberBenefitRuleUpsertParams) {
  return requestClient.post<{ rule: MemberBenefitRuleDTO }>(
    '/member/benefit/rule/upsert',
    params,
  );
}

/** 权益状态选项 */
export function getMemberBenefitStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberBenefitWebOptionsApi)
    .then((groups) => groups.statuses ?? [])
    .catch(() => []);
}

/** 权益发放来源选项 */
export function getMemberBenefitSourceOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberBenefitWebOptionsApi)
    .then((groups) => groups.sources ?? [])
    .catch(() => []);
}

/** 权益类型选项 */
export function getMemberBenefitTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberBenefitWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 权益规则类型选项（ext 带 configClass / fields，按类型动态渲染配置表单） */
export function getMemberBenefitRuleTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(RULE_OPTIONS_PATH, memberBenefitRuleWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 权益规则发放方式选项 */
export function getMemberBenefitRuleGrantTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(RULE_OPTIONS_PATH, memberBenefitRuleWebOptionsApi)
    .then((groups) => groups.grantTypes ?? [])
    .catch(() => []);
}

/** 权益规则状态选项（含 EnableEnum 内置兜底） */
export function getMemberBenefitRuleStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(RULE_OPTIONS_PATH, memberBenefitRuleWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
