import type { BaseDTO, BaseUpsertParams, PageParams, PageResult, WebOption } from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../../common';

/**
 * 租户（Tenant）模块接口
 * @description 对接 iam-server /tenant/**（org 域，实体 iam_tenant）：
 * - 查询以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - code 精确匹配（EQ），名称模糊匹配需传 nameLike（LIKE）
 * - /tenant/web-options 仅返回 { types } 一组字典
 * - upsert 幂等：带 id 更新，不带 id 新增；编码唯一性仅新增时后端校验，
 *   编码为租户唯一标识（沿用团队惯例，编辑模式不允许修改）
 * - 后端未提供删除接口，页面不提供删除入口
 * - 审计字段规范同 common.ts：新增/编辑一律不传，由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const TENANT_OPTIONS_PATH = '/iam/tenant/web-options';

/** 租户类型（对应后端 Tenant.Type） */
export type TenantType = 'SYS' | 'TENANT';

/** 租户实体 */
export interface TenantDTO extends BaseDTO {
  /** 租户编码（唯一标识） */
  code?: string;
  /** 租户名称 */
  name: string;
  /** 租户类型（SYS=系统租户 / TENANT=普通租户） */
  type?: TenantType;
  /** 联系人 */
  contact?: string;
  /** 邮箱 */
  email?: string;
  /** 地址 */
  address?: string;
  /** 网站（可多个） */
  websites?: string[];
  /** 过期时间（空表示长期有效） */
  expireTime?: string;
}

/** 租户分页查询参数 */
export interface TenantPageQuery extends PageParams {
  /** 租户编码（精确匹配） */
  code?: string;
  /** 租户名称（模糊匹配） */
  nameLike?: string;
  /** 租户类型 */
  type?: TenantType;
}

/** 租户新增/修改参数 */
export interface TenantUpsertParams extends BaseUpsertParams {
  /** 租户编码（新增必填；编辑模式不允许修改） */
  code?: string;
  /** 租户名称（必填） */
  name: string;
  /** 租户类型（必填） */
  type: TenantType;
  /** 联系人 */
  contact?: string;
  /** 邮箱 */
  email?: string;
  /** 地址 */
  address?: string;
  /** 网站（可多个，空/缺省为无） */
  websites?: string[];
  /** 过期时间（'yyyy-MM-dd HH:mm:ss'，不传表示长期有效） */
  expireTime?: string;
}

/** 租户类型内置兜底字典（label 与后端 Tenant.Type 的 desc 一致） */
export const TENANT_TYPE_OPTIONS: WebOption[] = [
  { code: 'SYS', name: '系统租户' },
  { code: 'TENANT', name: '普通租户' },
];

/**
 * 租户字典（web-options）
 * @description POST /tenant/web-options，返回 { types }。
 * 后端统一信封 { code, msg, data } 由请求层剥离，requestClient.post 直接返回 data 内的业务载荷
 */
async function tenantWebOptionsApi() {
  return requestClient.post<Record<string, WebOption[]>>(TENANT_OPTIONS_PATH);
}

/**
 * 租户类型下拉选项
 * @description 优先取 /tenant/web-options 的 types（已缓存，同一路径全局仅请求一次）；
 * 接口不可用或未返回时使用内置字典兜底，保证页面始终有选项可渲染
 */
export function getTenantTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(TENANT_OPTIONS_PATH, tenantWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : TENANT_TYPE_OPTIONS,
    )
    .catch(() => TENANT_TYPE_OPTIONS);
}

/**
 * 分页查询租户
 * @description POST /tenant/page
 */
export async function getTenantPageApi(params: TenantPageQuery) {
  return requestClient.post<PageResult<TenantDTO>>('/iam/tenant/page', params);
}

/**
 * 租户详情
 * @description POST /tenant/detail，仅需传 id
 */
export async function getTenantDetailApi(id: number) {
  return requestClient.post<TenantDTO>('/iam/tenant/detail', { id });
}

/**
 * 新增/修改租户（幂等 upsert）
 * @description POST /tenant/upsert：带 id 更新，不带 id 新增；
 * 请求体仅含业务字段，审计字段由后端注入
 */
export async function upsertTenantApi(params: TenantUpsertParams) {
  return requestClient.post<{ tenant: TenantDTO }>('/iam/tenant/upsert', params);
}
