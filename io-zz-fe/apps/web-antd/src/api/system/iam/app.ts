import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 应用（App）模块接口
 * @description 对接 iam-server /app/**（sso 模块，实体 iam_app）：
 * - 登录/刷新接口的 appCode 即 iam_app.code（如 ops-console），详见 auth.ts
 * - 查询以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - code/status 为精确匹配（EQ），名称模糊匹配需传 nameLike（LIKE）
 * - /app/web-options 返回 { loginTypes, oses, domainTypes, statuses } 等字典
 * - upsert 幂等：带 id 更新，不带 id 新增；编码唯一性仅新增时后端校验
 * - AppDTO.items（各端发布项）需查询传 needItems=true 才随结果返回
 * - 审计字段规范同 common.ts：新增/编辑一律不传，由后端从登录上下文注入
 * - 应用量统计走 POST /app/stat：过滤字段与列表查询一致 + stat 聚合配置，
 *   用法同 /account-session/stat
 */

/** web-options 缓存路径 */
const APP_OPTIONS_PATH = '/iam/app/web-options';

/** 应用端平台（对应后端 OsEnum） */
export type AppOs =
  | 'ANDROID'
  | 'API'
  | 'HARMONYOS'
  | 'IOS'
  | 'WEB'
  | 'WX_MINI_PROGRAM';

/** 登录方式（对应后端 LoginType） */
export type AppLoginType = 'PHONE_SMS' | 'REFRESH_TOKEN' | 'USERNAME_PASSWORD';

/** 应用领域类型（对应后端 io.zz.support.common.enums.DomainType） */
export type AppDomainType = 'EMPLOYEE';

/** 应用领域类型内置兜底字典 */
export const APP_DOMAIN_TYPE_OPTIONS: WebOption[] = [
  { code: 'EMPLOYEE', name: '企业内部员工' },
];

/** 应用发布项：同一应用不同平台（OS）的配置与版本 */
export interface AppItem extends BaseDTO {
  /** 所属应用 ID（iam_app.id） */
  appId?: number;
  /** 平台/操作系统 */
  os?: AppOs;
  /** 平台配置（键值对，如下载地址、包名等） */
  config?: null | Record<string, unknown>;
  /** 最新版本 */
  latestVersion?: string;
  /** 最小可用版本（低于此版本强制升级） */
  minSupportedVersion?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 应用发布项编辑参数（新增/修改应用时随 items 携带） */
export interface AppItemParams {
  /** 发布项 ID：编辑已有行时携带（appId 不允许变更）；新增行不带，由后端自动生成 */
  id?: number;
  /** 平台/操作系统（必填，同一应用同一平台仅一条） */
  os: AppOs;
  /** 最新版本 */
  latestVersion?: string;
  /** 最小可用版本（低于此版本强制升级） */
  minSupportedVersion?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 应用实体 */
export interface AppDTO extends BaseDTO {
  /** 应用编码（登录参数 appCode，如 console） */
  code: string;
  /** 应用名称 */
  name: string;
  /** 应用领域类型（DomainType） */
  domainType?: AppDomainType;
  /** 应用密钥（接口签名/服务端调用凭证） */
  appSecret?: string;
  /** 允许的登录方式（为空表示不限制） */
  allowLoginTypes?: AppLoginType[];
  /** accessToken 有效期（秒），为空使用全局默认 */
  accessTokenTtl?: number;
  /** refreshToken 有效期（秒），为空使用全局默认 */
  refreshTokenTtl?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 各端发布项（查询传 needItems=true 才返回） */
  items?: AppItem[];
}

/** 应用分页查询参数 */
export interface AppPageQuery extends PageParams {
  /** 应用编码（精确匹配） */
  code?: string;
  /** 应用名称（模糊匹配） */
  nameLike?: string;
  /** 应用领域类型（精确匹配） */
  domainType?: AppDomainType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否携带各端发布项 items */
  needItems?: boolean;
}

/** 应用列表查询参数（POST /app/list：全量返回、无分页） */
export interface AppListQuery {
  /** 应用编码（精确匹配） */
  code?: string;
  /** 应用名称（模糊匹配） */
  nameLike?: string;
  /** 应用领域类型（精确匹配） */
  domainType?: AppDomainType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否携带各端发布项 items */
  needItems?: boolean;
}

/**
 * 应用新增/修改参数
 * @description 仅业务字段 + 可选 id；可随 items 维护各端发布项：
 * - 新增行（无 id）：后端按 os 插入并绑定当前应用
 * - 编辑行（带 id）：按 id 更新内容，appId 不允许变更
 * - 后端当前仅支持新增与修改（无删除语义），页面不提供删除已保存发布项
 */
export interface AppUpsertParams extends BaseUpsertParams {
  /** 应用编码（新增必填；编辑模式不允许修改） */
  code?: string;
  /** 应用名称（必填） */
  name: string;
  /** 应用领域类型（默认 EMPLOYEE） */
  domainType?: AppDomainType;
  /** 应用密钥（新增留空自动生成；编辑留空表示不修改） */
  appSecret?: string;
  /** 允许的登录方式（留空表示不限制） */
  allowLoginTypes?: AppLoginType[];
  /** accessToken 有效期（秒），留空使用全局默认 */
  accessTokenTtl?: number;
  /** refreshToken 有效期（秒），留空使用全局默认 */
  refreshTokenTtl?: number;
  /** 状态（EnableEnum） */
  status: EnableStatus;
  /** 各端发布项：新增行不带 id；编辑行带 id */
  items?: AppItemParams[];
}

/** 登录方式内置兜底字典（label 与后端 LoginType 的 desc 一致） */
export const APP_LOGIN_TYPE_OPTIONS: WebOption[] = [
  { code: 'USERNAME_PASSWORD', name: '用户+密码' },
  { code: 'PHONE_SMS', name: '手机+短信' },
  { code: 'REFRESH_TOKEN', name: 'ID, 适用于刷新token场景' },
];

/**
 * 应用字典（web-options）
 * @description POST /app/web-options，返回 { loginTypes, oses, domainTypes, statuses } 等
 */
async function appWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(APP_OPTIONS_PATH);
}

/**
 * 分页查询应用
 * @description POST /app/page
 */
export async function getAppPageApi(params: AppPageQuery) {
  return requestClient.post<PageResult<AppDTO>>('/iam/app/page', params);
}

/**
 * 应用列表（全量）
 * @description POST /app/list：返回 List<AppDTO>；传 status 可按状态过滤，
 * needItems=true 时随结果携带各端发布项 items
 */
export async function getAppListApi(params?: AppListQuery) {
  return requestClient.post<AppDTO[]>('/iam/app/list', params ?? {});
}

/**
 * 应用详情（含各端发布项 items）
 * @description POST /app/detail
 */
export async function getAppDetailApi(id: number) {
  return requestClient.post<AppDTO>('/iam/app/detail', { id, needItems: true });
}

/**
 * 新增/修改应用（幂等 upsert）
 * @description POST /app/upsert：带 id 更新，不带 id 新增；
 * 请求体仅含业务字段，审计字段由后端注入
 */
export async function upsertAppApi(params: AppUpsertParams) {
  return requestClient.post<{ app: AppDTO }>('/iam/app/upsert', params);
}

/**
 * 登录方式下拉选项
 * @description 优先取 /app/web-options 的 loginTypes（已缓存，同一路径全局仅请求一次）；
 * 接口不可用或未返回时使用内置字典兜底，保证页面始终有选项可渲染
 */
export function getAppLoginTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(APP_OPTIONS_PATH, appWebOptionsApi)
    .then((groups) =>
      groups.loginTypes?.length ? groups.loginTypes : APP_LOGIN_TYPE_OPTIONS,
    )
    .catch(() => APP_LOGIN_TYPE_OPTIONS);
}

/**
 * 应用领域类型下拉选项
 * @description 优先取 /app/web-options 的 domainTypes，接口不可用时用内置字典兜底
 */
export function getAppDomainTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(APP_OPTIONS_PATH, appWebOptionsApi)
    .then((groups) =>
      groups.domainTypes?.length ? groups.domainTypes : APP_DOMAIN_TYPE_OPTIONS,
    )
    .catch(() => APP_DOMAIN_TYPE_OPTIONS);
}

/**
 * 应用端平台（OS）下拉选项
 * @description 完全以 POST /app/web-options 返回的 oses 为准（接口不可用时返回空数组，
 * 不做内置兜底，由页面决定为空态展示）
 */
export async function getAppOsOptions(): Promise<WebOption[]> {
  try {
    const groups = await cachedWebOptions(APP_OPTIONS_PATH, appWebOptionsApi);
    return groups.oses ?? [];
  } catch {
    return [];
  }
}

/**
 * 应用状态下拉选项
 * @description 优先取 /app/web-options 的 statuses；
 * 接口不可用或未返回时，使用 EnableEnum 内置字典兜底
 */
export function getAppStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(APP_OPTIONS_PATH, appWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 统计指标项（聚合方式 + 参与聚合的字段 + 结果别名） */
export interface AppStatItem {
  /** 结果字段别名（作为返回 JSON 的 key，建议显式指定便于前端取值） */
  alias?: string;
  /** 参与聚合的字段（如按应用主键计数传 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN，对应后端 StatType 枚举） */
  statType: string;
}

/** 单组统计配置（分组字段 + 指标集合） */
export interface AppStatGroup {
  /** 分组字段（GroupField 结构，如 { field: 'status' } 或 { field: 'loginTime', function: 'date' }） */
  groupByFields: StatGroupField[];
  /** 聚合指标列表 */
  items: AppStatItem[];
}

/**
 * 应用统计请求参数（POST /app/stat）
 * @description 对应后端 StatReq：过滤条件 + stat 聚合配置
 * - 过滤字段取值语义与 AppListQuery 一致（code EQ / nameLike LIKE / status EQ）
 * - stat 为分组聚合配置，与 /account-session/stat 用法一致
 */
export interface AppStatParams {
  /** 应用编码（精确匹配） */
  code?: string;
  /** 应用名称（模糊匹配） */
  nameLike?: string;
  /** 应用领域类型（精确匹配） */
  domainType?: AppDomainType;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 统计配置（分组字段 + 聚合指标） */
  stat: AppStatGroup;
}

/** 应用统计结果行：分组字段值 + 各聚合指标值（未指定 alias 时 key 由后端决定） */
export interface AppStatRow {
  [key: string]: unknown;
}

/**
 * 应用量统计（分组聚合计数）
 * @description POST /app/stat，返回按 groupByFields 分组、items 逐项聚合后的行数组；
 * 例如按状态统计应用量：stat.groupByFields=[{ field: 'status' }]、
 * items=[{ statType: 'COUNT', field: 'id', alias: 'appCount' }]，
 * 返回形如 [{ status: 'ENABLE', appCount: n }, { status: 'DISABLE', appCount: m }]
 */
export async function getAppStatApi(params: AppStatParams) {
  return requestClient.post<AppStatRow[]>('/iam/app/stat', params);
}
