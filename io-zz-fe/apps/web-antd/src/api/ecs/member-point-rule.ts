// 会员积分规则模块接口（积分账户下的获得/消耗规则）
// 对接 ecs-server /member/account/point/rule/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 规则编码（code）由后端自动生成，新增/编辑均不传、不可改；
// 规则参数全部走 config JSON（结构由 type 决定，字段元数据见 web-options 的 types[].ext.fields）；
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
const OPTIONS_PATH = '/ecs/member/account/point/rule/web-options';

/** 积分方向（对应后端 MemberAccountPointRule.Direction，与 type 一一对应） */
export type MemberPointRuleDirection = 'CONSUME' | 'EARN';

/** 规则类型（对应后端 MemberAccountPointRule.Type） */
export type MemberPointRuleType = 'CHECKIN' | 'CONSUMPTION' | 'DEDUCT';

/** 规则配置字段元数据（web-options types[].ext.fields 项，后端反射配置类生成） */
export interface MemberPointRuleConfigField {
  /** 字段名（config JSON 的键） */
  name: string;
  /** 字段类型（简单类名，如 BigDecimal / Integer） */
  type: string;
  /** 枚举可选值（type 为枚举时有值） */
  values?: string[];
}

/** 规则类型选项扩展信息（web-options types[].ext） */
export interface MemberPointRuleTypeExt {
  /** 该类型固定的积分方向 */
  direction?: MemberPointRuleDirection;
  /** 配置类名（后端反射生成，仅说明用） */
  configClass?: string;
  /** 配置字段元数据（前端按类型动态渲染配置表单） */
  fields?: MemberPointRuleConfigField[];
}

/** 会员积分规则实体 */
export interface MemberPointRuleDTO extends BaseDTO {
  /** 规则编码（唯一，新增时由后端自动生成） */
  code?: string;
  /** 规则名称 */
  name?: string;
  /** 积分方向：EARN-获得 / CONSUME-消耗 */
  direction?: MemberPointRuleDirection;
  /** 规则类型：CONSUMPTION-消费 / CHECKIN-签到 / DEDUCT-抵扣 */
  type?: MemberPointRuleType;
  /** 规则说明 */
  description?: string;
  /** 规则配置（结构由 type 决定） */
  config?: null | Record<string, unknown>;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 积分规则分页查询参数 */
export interface MemberPointRulePageQuery extends PageParams {
  /** 规则编码（精确匹配） */
  code?: string;
  /** 规则名称（精确匹配） */
  name?: string;
  /** 积分方向 */
  direction?: MemberPointRuleDirection;
  /** 规则类型 */
  type?: MemberPointRuleType;
  /** 状态 */
  status?: EnableStatus;
}

/** 积分规则列表查询参数（不分页，后端默认 limit 200） */
export interface MemberPointRuleListQuery {
  /** 批量ID */
  ids?: number[];
  /** 规则编码（精确匹配） */
  code?: string;
  /** 规则名称（精确匹配） */
  name?: string;
  /** 积分方向 */
  direction?: MemberPointRuleDirection;
  /** 规则类型 */
  type?: MemberPointRuleType;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 积分规则新增/修改参数（仅业务字段 + 可选 id；审计字段不传；code 由后端生成） */
export interface MemberPointRuleUpsertParams extends BaseUpsertParams {
  name: string;
  /** 积分方向（可不传，按 type 补全；传了必须与 type 匹配） */
  direction?: MemberPointRuleDirection;
  type: MemberPointRuleType;
  /** 规则说明 */
  description?: string;
  /** 规则配置（按 type 传对应结构，字段见 web-options 的 types[].ext.fields） */
  config: Record<string, unknown>;
  status?: EnableStatus;
}

/** 积分规则字典（web-options） */
async function memberPointRuleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberPointRulePageApi(params: MemberPointRulePageQuery) {
  return requestClient.post<PageResult<MemberPointRuleDTO>>(
    '/ecs/member/account/point/rule/page',
    params,
  );
}

/** 列表查询（不分页，用于反查） */
export async function getMemberPointRuleListApi(params: MemberPointRuleListQuery) {
  return requestClient.post<MemberPointRuleDTO[]>(
    '/ecs/member/account/point/rule/list',
    params,
  );
}

/** 详情 */
export async function getMemberPointRuleDetailApi(id: number) {
  return requestClient.post<MemberPointRuleDTO>('/ecs/member/account/point/rule/detail', { id });
}

/** 新增/修改（幂等 upsert；更新时不传 code） */
export async function upsertMemberPointRuleApi(params: MemberPointRuleUpsertParams) {
  return requestClient.post<{ rule: MemberPointRuleDTO }>(
    '/ecs/member/account/point/rule/upsert',
    params,
  );
}

/** 积分方向下拉选项 */
export function getMemberPointRuleDirectionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberPointRuleWebOptionsApi)
    .then((groups) => groups.directions ?? [])
    .catch(() => []);
}

/** 规则类型下拉选项（ext 带 direction / configClass / fields） */
export function getMemberPointRuleTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberPointRuleWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberPointRuleStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberPointRuleWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
