import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
} from '../../common';
import { ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 短链接（ShortUrl）模块接口
 * @description 对接 infra-server /short-url/** 与 /short-url-rule/**（基础设施域，代理前缀 /api/infra）：
 * - 短链规则（short-url-rule）：code 规则编码、name 规则名称、originalHost 原始主机域名、
 *   shortCodeHost 短码主机域名、expireSec 过期时长（秒）、maxAccessLimit 最大访问次数限制、
 *   status 状态（ENABLE/DISABLE）；短链通过 ruleCode 关联规则
 * - 短链记录（short-url）：ruleCode 关联规则编码、path 原始路径、shortCode 短码、
 *   accessCount 访问次数、openTime 开启时间、closeTime 关闭/过期时间
 * - /short-url/get 按 ruleCode + path 生成/查询短链（返回 shortUrl 完整短链地址 + closeTime 过期时间）
 * - /short-url/r/{shortUrlCode} 为后端重定向入口（GET），前端页面无需调用，跳转由后端完成
 * - 规则 upsert 为幂等新增/修改：带 id 即更新、不带即新增；审计字段由后端注入，前端不传
 */

/* ============================ 短链规则（short-url-rule） ============================ */

/** 短链规则状态（与后端 ShortUrlRule.Status 对应） */
export type ShortUrlRuleStatus = 'DISABLE' | 'ENABLE';

/** 状态选项（与后端 ENABLE/DISABLE 对齐，复用公共内置兜底） */
export function getShortUrlRuleStatusOptions(): Promise<WebOption[]> {
  return Promise.resolve(ENABLE_STATUS_OPTIONS);
}

/** 短链规则 DTO */
export interface ShortUrlRuleDTO extends BaseDTO {
  /** 规则编码（唯一键，短链通过 ruleCode 引用此字段） */
  code?: string;
  /** 规则名称 */
  name?: string;
  /** 原始主机域名（生成短链时拼接原始路径） */
  originalHost?: string;
  /** 短码主机域名（短链对外访问域名） */
  shortCodeHost?: string;
  /** 过期时长（秒）：短链超过此时长后失效，0 或不传表示不限制 */
  expireSec?: number;
  /** 最大访问次数限制：超过后短链失效，0 或不传表示不限制 */
  maxAccessLimit?: number;
  /** 状态 */
  status?: ShortUrlRuleStatus;
}

/** 规则查询条件（分页） */
export interface ShortUrlRulePageQuery extends PageParams {
  /** 规则名称模糊匹配 */
  nameLike?: string;
  /** 规则编码（精确） */
  code?: string;
  /** 状态（精确） */
  status?: ShortUrlRuleStatus;
}

/** 规则列表查询条件（不分页） */
export interface ShortUrlRuleListQuery {
  /** 状态（精确） */
  status?: ShortUrlRuleStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改参数（审计字段由后端注入，前端不传） */
export interface ShortUrlRuleUpsertParams extends BaseUpsertParams {
  /** 规则编码（唯一，创建后不可修改） */
  code: string;
  /** 规则名称 */
  name: string;
  /** 原始主机域名 */
  originalHost?: string;
  /** 短码主机域名 */
  shortCodeHost?: string;
  /** 过期时长（秒） */
  expireSec?: number;
  /** 最大访问次数限制 */
  maxAccessLimit?: number;
  /** 状态 */
  status?: ShortUrlRuleStatus;
}

/** 分页查询 */
export async function getShortUrlRulePageApi(params: ShortUrlRulePageQuery) {
  return requestClient.post<PageResult<ShortUrlRuleDTO>>('/infra/short-url-rule/page', params);
}

/** 列表查询（不分页，供短链查询的 ruleCode 下拉与生成器使用） */
export async function getShortUrlRuleListApi(params?: ShortUrlRuleListQuery) {
  return requestClient.post<ShortUrlRuleDTO[]>('/infra/short-url-rule/list', params ?? {});
}

/** 详情 */
export async function getShortUrlRuleDetailApi(id: number) {
  return requestClient.post<ShortUrlRuleDTO>('/infra/short-url-rule/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertShortUrlRuleApi(params: ShortUrlRuleUpsertParams) {
  return requestClient.post<{ rule: ShortUrlRuleDTO }>('/infra/short-url-rule/upsert', params);
}

/** 规则下拉选项（code → name，供短链查询 ruleCode 过滤与生成器使用） */
export async function getShortUrlRuleOptions(): Promise<WebOption[]> {
  const list = await getShortUrlRuleListApi({ limitSize: 200 });
  return (list ?? [])
    .map((item) => ({ code: item.code ?? '', name: item.name ?? item.code ?? '' }))
    .filter((item) => Boolean(item.code));
}

/* ============================ 短链记录（short-url） ============================ */

/** 根据规则与路径获取短链入参 */
export interface ShortUrlGetReq {
  /** 规则编码（关联 short_url_rule.code，必填） */
  ruleCode: string;
  /** 原始路径（必填） */
  path: string;
}

/** 根据规则与路径获取短链响应 */
export interface ShortUrlGetResp {
  /** 生成的短链完整地址 */
  shortUrl?: string;
  /** 链接关闭/过期时间 */
  closeTime?: string;
}

/** 短链 DTO */
export interface ShortUrlDTO extends BaseDTO {
  /** 关联的规则编码（对应 short_url_rule.code） */
  ruleCode?: string;
  /** 原始路径 */
  path?: string;
  /** 短码 */
  shortCode?: string;
  /** 访问次数（累计点击/访问计数） */
  accessCount?: number;
  /** 开启时间 */
  openTime?: string;
  /** 关闭/过期时间（为空表示长期有效） */
  closeTime?: string;
}

/** 短链查询条件（分页） */
export interface ShortUrlPageQuery extends PageParams {
  /** 规则编码（精确） */
  ruleCode?: string;
  /** 原始路径模糊匹配 */
  path?: string;
  /** 短码（精确） */
  shortCode?: string;
}

/** 分页查询 */
export async function getShortUrlPageApi(params: ShortUrlPageQuery) {
  return requestClient.post<PageResult<ShortUrlDTO>>('/infra/short-url/page', params);
}

/** 列表查询（不分页） */
export async function getShortUrlListApi(params?: Partial<ShortUrlPageQuery>) {
  return requestClient.post<ShortUrlDTO[]>('/infra/short-url/list', params ?? {});
}

/** 详情 */
export async function getShortUrlDetailApi(id: number) {
  return requestClient.post<ShortUrlDTO>('/infra/short-url/detail', { id });
}

/** 按规则与路径获取短链（生成/查询，返回完整短链地址与过期时间） */
export async function getShortUrlApi(params: ShortUrlGetReq) {
  return requestClient.post<ShortUrlGetResp>('/infra/short-url/get', params);
}
