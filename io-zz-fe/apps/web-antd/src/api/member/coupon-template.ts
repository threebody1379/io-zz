// 优惠券模板模块接口（对接 member-server /member/coupon/template/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 模板编码与已发放数量由后端生成/维护，前端不传、不可改；
// 类型专属参数全部走 config JSON（结构由 type 决定，字段元数据见 web-options 的 types[].ext.fields）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）。
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** 服务内路径前缀（网关 /member 前缀由请求层处理） */
const BASE_PATH = '/member/coupon/template';

/** web-options 缓存路径 */
const OPTIONS_PATH = `${BASE_PATH}/web-options`;

/** 券类型（对应后端 CouponTemplate.Type） */
export type CouponTemplateType =
  /** 折扣券 */
  | 'DISCOUNT'
  /** 固定金额券 */
  | 'FIXED_AMOUNT';

/** 发放方式（对应后端 CouponTemplate.GrantType） */
export type CouponGrantType =
  /** 系统自动发放 */
  | 'AUTO'
  /** 会员主动领取 */
  | 'CLAIM'
  /** 后台发放 */
  | 'MANUAL';

/** config 字段元数据（web-options types[].ext.fields 项，后端反射配置类生成） */
export interface CouponConfigField {
  /** 字段名（config JSON 的键） */
  name: string;
  /** 字段类型（简单类名，如 BigDecimal） */
  type: string;
  /** 枚举可选值（type 为枚举时有值） */
  values?: string[];
}

/** 券类型选项扩展信息（web-options types[].ext） */
export interface CouponTemplateTypeExt {
  /** 配置类名（后端反射生成，仅说明用） */
  configClass?: string;
  /** 配置字段元数据（前端按类型动态渲染配置表单） */
  fields?: CouponConfigField[];
}

/** 优惠券模板实体（member_coupon_template） */
export interface CouponTemplateDTO extends BaseDTO {
  /** 模板编码（唯一，后端生成，不可修改） */
  code?: string;
  /** 模板名称 */
  name?: string;
  /** 券类型 */
  type?: CouponTemplateType;
  /** 发放方式 */
  grantType?: CouponGrantType;
  /** 模板说明 */
  description?: string;
  /** 类型专属配置（结构由 type 决定） */
  config?: null | Record<string, unknown>;
  /** 发行总量（0 表示不限） */
  totalCount?: number;
  /** 已发放数量（后端维护，不可修改） */
  issuedCount?: number;
  /** 单个会员限领数量（0 表示不限） */
  perMemberLimit?: number;
  /** 发放后有效天数（0 表示长期有效） */
  validDays?: number;
  /** 可发放开始时间（空表示不限） */
  grantStartTime?: string;
  /** 可发放结束时间（空表示不限） */
  grantEndTime?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 优惠券模板分页查询参数（code/name/grantType 等为精确匹配） */
export interface CouponTemplatePageQuery extends PageParams {
  /** 模板编码（精确匹配） */
  code?: string;
  /** 模板名称（精确匹配） */
  name?: string;
  /** 模板名称（模糊匹配） */
  nameLike?: string;
  /** 券类型 */
  type?: CouponTemplateType;
  /** 发放方式 */
  grantType?: CouponGrantType;
  /** 状态 */
  status?: EnableStatus;
  /** 排序项（如 id__DESC） */
  sort?: string[];
}

/** 优惠券模板列表查询参数（不分页，后端默认 limit 200） */
export interface CouponTemplateListQuery {
  /** 批量ID */
  ids?: number[];
  /** 模板编码（精确匹配） */
  code?: string;
  /** 模板名称（精确匹配） */
  name?: string;
  /** 模板名称（模糊匹配） */
  nameLike?: string;
  /** 券类型 */
  type?: CouponTemplateType;
  /** 发放方式 */
  grantType?: CouponGrantType;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/**
 * 模板新增/修改参数（仅业务字段 + 可选 id；审计字段不传）
 * @description 修改只提交需要变更的字段；清空 grantStartTime/grantEndTime 需通过 updateNullFields 显式声明。
 */
export interface CouponTemplateUpsertParams extends BaseUpsertParams {
  name: string;
  type: CouponTemplateType;
  /** 按 type 传对应结构的 JSON，字段见 web-options 的 types[].ext.fields */
  config: Record<string, unknown>;
  grantType?: CouponGrantType;
  description?: string;
  /** 发行总量（0 表示不限） */
  totalCount?: number;
  /** 单个会员限领数量（0 表示不限） */
  perMemberLimit?: number;
  /** 发放后有效天数（0 表示长期有效） */
  validDays?: number;
  /** ISO 时间字符串：yyyy-MM-ddTHH:mm:ss */
  grantStartTime?: string;
  /** ISO 时间字符串：yyyy-MM-ddTHH:mm:ss */
  grantEndTime?: string;
  status?: EnableStatus;
  /** 需要显式置空的 Java 属性名（如 grantEndTime） */
  updateNullFields?: string[];
}

/** 模板统计指标 */
export interface CouponTemplateStatItem {
  /** 结果字段别名（未指定时后端按统计方式_字段命名） */
  alias?: string;
  /** 是否去重统计 */
  distinct?: boolean;
  /** 聚合字段（驼峰属性名，如 id） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN 等） */
  statType: string;
}

/** 模板统计请求（过滤条件与列表一致） */
export interface CouponTemplateStatQuery {
  code?: string;
  name?: string;
  nameLike?: string;
  type?: CouponTemplateType;
  grantType?: CouponGrantType;
  status?: EnableStatus;
  stat: {
    groupByFields?: StatGroupField[];
    items: CouponTemplateStatItem[];
    limit?: number;
  };
}

/** 模板统计结果行（分组字段值 + 各聚合指标值） */
export interface CouponTemplateStatRow {
  type?: CouponTemplateType;
  status?: EnableStatus;
  [key: string]: unknown;
}

/** 模板字典（web-options） */
async function couponTemplateWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getCouponTemplatePageApi(
  params: CouponTemplatePageQuery,
) {
  return requestClient.post<PageResult<CouponTemplateDTO>>(
    `${BASE_PATH}/page`,
    params,
  );
}

/** 列表查询（不分页，发放优惠券时选模板用） */
export async function getCouponTemplateListApi(
  params: CouponTemplateListQuery = {},
) {
  return requestClient.post<CouponTemplateDTO[]>(`${BASE_PATH}/list`, params);
}

/** 详情 */
export async function getCouponTemplateDetailApi(id: number) {
  return requestClient.post<CouponTemplateDTO>(`${BASE_PATH}/detail`, { id });
}

/** 新增/修改（幂等 upsert；不传 code / issuedCount） */
export async function upsertCouponTemplateApi(
  params: CouponTemplateUpsertParams,
) {
  return requestClient.post<{ template: CouponTemplateDTO }>(
    `${BASE_PATH}/upsert`,
    params,
  );
}

/** 模板统计（分组聚合），返回行数组 */
export async function getCouponTemplateStatApi(
  params: CouponTemplateStatQuery,
) {
  return requestClient.post<CouponTemplateStatRow[]>(
    `${BASE_PATH}/stat`,
    params,
  );
}

/** 券类型选项（ext 带 configClass / fields） */
export function getCouponTemplateTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, couponTemplateWebOptionsApi)
    .then((groups) => groups.types ?? [])
    .catch(() => []);
}

/** 发放方式选项 */
export function getCouponGrantTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, couponTemplateWebOptionsApi)
    .then((groups) => groups.grantTypes ?? [])
    .catch(() => []);
}

/** 模板状态选项（含 EnableEnum 内置兜底） */
export function getCouponTemplateStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, couponTemplateWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
