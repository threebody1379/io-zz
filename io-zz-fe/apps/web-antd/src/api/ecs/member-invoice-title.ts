// 会员发票抬头模块接口
// 对接 ecs-server /member/invoice/title/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 单位抬头（COMPANY）必须传 taxNo；特性位（默认抬头）为增量语义；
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
const OPTIONS_PATH = '/ecs/member/invoice/title/web-options';

/** 抬头类型（对应后端 MemberInvoiceTitle.Type） */
export type MemberInvoiceTitleType = 'COMPANY' | 'PERSONAL';

/** 抬头特性位（对应后端 MemberInvoiceTitle.Feature，BitMask） */
export type MemberInvoiceTitleFeature = 'DEFAULT';

/** 会员发票抬头实体 */
export interface MemberInvoiceTitleDTO extends BaseDTO {
  /** 会员ID */
  memberId?: number;
  /** 抬头类型：PERSONAL-个人 / COMPANY-单位 */
  type?: MemberInvoiceTitleType;
  /** 抬头名称（个人姓名或单位名称） */
  title?: string;
  /** 纳税人识别号（单位必填） */
  taxNo?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 特性位展开（默认抬头） */
  features?: MemberInvoiceTitleFeature[];
}

/** 会员发票抬头分页查询参数 */
export interface MemberInvoiceTitlePageQuery extends PageParams {
  /** 会员ID */
  memberId?: number;
  /** 抬头类型 */
  type?: MemberInvoiceTitleType;
  /** 抬头名称（精确匹配） */
  title?: string;
  /** 状态 */
  status?: EnableStatus;
}

/** 会员发票抬头列表查询参数（不分页，后端默认 limit 200） */
export interface MemberInvoiceTitleListQuery {
  /** 批量ID */
  ids?: number[];
  /** 会员ID */
  memberId?: number;
  /** 抬头类型 */
  type?: MemberInvoiceTitleType;
  /** 抬头名称（精确匹配） */
  title?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 会员发票抬头新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MemberInvoiceTitleUpsertParams extends BaseUpsertParams {
  memberId: number;
  type: MemberInvoiceTitleType;
  title: string;
  /** 纳税人识别号（单位抬头必填） */
  taxNo?: string;
  status?: EnableStatus;
  /** 需要置位的特性位（默认抬头，设置时自动清掉该会员其它抬头的默认位） */
  enabledFeatures?: MemberInvoiceTitleFeature[];
  /** 需要清位的特性位 */
  disabledFeatures?: MemberInvoiceTitleFeature[];
}

/** 会员发票抬头字典（web-options） */
async function memberInvoiceTitleWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberInvoiceTitlePageApi(params: MemberInvoiceTitlePageQuery) {
  return requestClient.post<PageResult<MemberInvoiceTitleDTO>>(
    '/ecs/member/invoice/title/page',
    params,
  );
}

/** 列表查询（不分页，用于反查） */
export async function getMemberInvoiceTitleListApi(params: MemberInvoiceTitleListQuery) {
  return requestClient.post<MemberInvoiceTitleDTO[]>(
    '/ecs/member/invoice/title/list',
    params,
  );
}

/** 详情 */
export async function getMemberInvoiceTitleDetailApi(id: number) {
  return requestClient.post<MemberInvoiceTitleDTO>('/ecs/member/invoice/title/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertMemberInvoiceTitleApi(params: MemberInvoiceTitleUpsertParams) {
  return requestClient.post<{ invoiceTitle: MemberInvoiceTitleDTO }>(
    '/ecs/member/invoice/title/upsert',
    params,
  );
}

/** 抬头类型下拉选项 */
export function getMemberInvoiceTitleTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberInvoiceTitleWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberInvoiceTitleStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberInvoiceTitleWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 特性位下拉选项 */
export function getMemberInvoiceTitleFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberInvoiceTitleWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
