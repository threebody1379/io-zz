import type {
  BaseDTO,
  PageParams,
  PageResult,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../../common';
import type { AppLoginType, AppOs } from './app';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../../common';
import { APP_LOGIN_TYPE_OPTIONS } from './app';

/**
 * 账号会话（用户登录日志）模块接口
 * @description 对接 iam-server /account-session/**（sso 模块，实体 iam_account_session，
 * 记录用户登录/刷新 token 的设备与时间，刷新时沿用同一条会话）：
 * - 会话由登录/刷新流程自动产生，管理端只读查询，支持强制退出：
 *   POST /account-session/upsert 传 { id, status: 'LOGGED_OUT' }，将 LOGGED_IN 更新为
 *   LOGGED_OUT（后端仅支持该状态，不支持人工新增 LOGGED_IN 会话）
 * - 查询以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）；
 *   accountName/appName 精确匹配走 accountName/appName，模糊匹配传 accountNameLike/appNameLike（LIKE）
 * - /account-session/web-options 返回 { sessionStatuses, loginTypes, loginOss } 三组字典
 * - 审计字段规范同 common.ts：更新请求只传 id/status，其余字段由后端处理
 */

/** web-options 缓存路径 */
const ACCOUNT_SESSION_OPTIONS_PATH = '/iam/account-session/web-options';

/** 会话状态（对应后端 AccountSession.Status） */
export type AccountSessionStatus = 'LOGGED_IN' | 'LOGGED_OUT';

/** 会话实体/DTO（POST /account-session/page、/account-session/detail 返回记录） */
export interface AccountSessionDTO extends BaseDTO {
  /** 所属应用 ID（登录时按 appCode 解析，落库快照） */
  appId?: number;
  /** 应用名称（登录时快照） */
  appName?: string;
  /** 账号 ID */
  accountId?: number;
  /** 用户名 */
  accountName?: string;
  /** 会话状态（LOGGED_IN 已登录 / LOGGED_OUT 已退出） */
  status?: AccountSessionStatus;
  /** 登录方式（对应后端 LoginType） */
  loginType?: AppLoginType;
  /** 登录 IP */
  loginIp?: string;
  /** 登录平台（对应后端 OsEnum） */
  loginOs?: AppOs;
  /** 登录版本 */
  loginVersion?: string;
  /** 登录时间 */
  loginTime?: string;
  /** 刷新次数 */
  refreshTimes?: number;
  /** 最近一次刷新 IP */
  refreshIp?: string;
  /** 最近一次刷新平台 */
  refreshOs?: AppOs;
  /** 最近一次刷新版本 */
  refreshVersion?: string;
  /** 最近一次刷新时间 */
  refreshTime?: string;
  /** 退出时间（未退出为空） */
  logoutTime?: string;
}

/** 会话分页查询参数（对应后端 AccountSessionService.PageReq） */
export interface AccountSessionPageQuery extends PageParams {
  /** 会话 ID */
  id?: number;
  /** 应用名称（精确匹配） */
  appName?: string;
  /** 应用名称（模糊匹配） */
  appNameLike?: string;
  /** 账号 ID（精确匹配） */
  accountId?: number;
  /** 用户名（精确匹配） */
  accountName?: string;
  /** 用户名（模糊匹配） */
  accountNameLike?: string;
  /** 会话状态（LOGGED_IN / LOGGED_OUT） */
  status?: AccountSessionStatus;
  /** 登录方式 */
  loginType?: AppLoginType;
  /** 登录平台 */
  loginOs?: AppOs;
  /** 排序（如 ["loginTime__DESC"]，不传后端默认 id__DESC） */
  sort?: string[];
}

/** 会话更新参数（强制退出） */
export interface AccountSessionUpsertParams {
  /** 会话 ID */
  id: number;
  /** 目标状态：后端仅支持 LOGGED_OUT（强制退出） */
  status: Extract<AccountSessionStatus, 'LOGGED_OUT'>;
}

/** 会话状态内置兜底字典（label 与后端 AccountSession.Status 的 desc 一致） */
export const SESSION_STATUS_OPTIONS: WebOption[] = [
  { code: 'LOGGED_IN', name: '已登录' },
  { code: 'LOGGED_OUT', name: '已退出' },
];

/** 登录平台内置兜底字典（label 与后端 OsEnum 的 desc 一致） */
export const SESSION_LOGIN_OS_OPTIONS: WebOption[] = [
  { code: 'ANDROID', name: '安卓' },
  { code: 'IOS', name: 'iOS' },
  { code: 'WEB', name: 'Web' },
  { code: 'API', name: '开放接口(服务端)' },
  { code: 'HARMONYOS', name: '鸿蒙' },
  { code: 'WX_MINI_PROGRAM', name: '微信小程序' },
];

/**
 * 会话字典（web-options）
 * @description POST /account-session/web-options，返回 { sessionStatuses, loginTypes, loginOss }
 */
async function accountSessionWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(ACCOUNT_SESSION_OPTIONS_PATH);
}

/** 会话状态下拉选项（/account-session/web-options sessionStatuses，失败用内置字典兜底） */
export function getAccountSessionStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ACCOUNT_SESSION_OPTIONS_PATH, accountSessionWebOptionsApi)
    .then((groups) =>
      groups.sessionStatuses?.length
        ? groups.sessionStatuses
        : SESSION_STATUS_OPTIONS,
    )
    .catch(() => SESSION_STATUS_OPTIONS);
}

/** 登录方式下拉选项（/account-session/web-options loginTypes，失败用内置字典兜底） */
export function getAccountSessionLoginTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ACCOUNT_SESSION_OPTIONS_PATH, accountSessionWebOptionsApi)
    .then((groups) =>
      groups.loginTypes?.length ? groups.loginTypes : APP_LOGIN_TYPE_OPTIONS,
    )
    .catch(() => APP_LOGIN_TYPE_OPTIONS);
}

/** 登录平台下拉选项（/account-session/web-options loginOss，失败用内置字典兜底） */
export function getAccountSessionLoginOsOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ACCOUNT_SESSION_OPTIONS_PATH, accountSessionWebOptionsApi)
    .then((groups) =>
      groups.loginOss?.length ? groups.loginOss : SESSION_LOGIN_OS_OPTIONS,
    )
    .catch(() => SESSION_LOGIN_OS_OPTIONS);
}

/**
 * 会话分页查询（用户登录日志列表）
 * @description POST /account-session/page；空字段一律不传（空字符串会触发后端参数校验失败）
 */
export async function getAccountSessionPageApi(params: AccountSessionPageQuery) {
  return requestClient.post<PageResult<AccountSessionDTO>>(
    '/iam/account-session/page',
    params,
  );
}

/**
 * 会话详情（用户登录日志详情）
 * @description POST /account-session/detail，返回单条 AccountSessionDTO
 */
export async function getAccountSessionDetailApi(id: number) {
  return requestClient.post<AccountSessionDTO>('/iam/account-session/detail', { id });
}

/**
 * 更新会话（强制退出/下线）
 * @description POST /account-session/upsert：传 { id, status: 'LOGGED_OUT' }，
 * 将 LOGGED_IN 会话强制更新为 LOGGED_OUT；请求体仅含 id/status，其余字段由后端处理
 */
export async function upsertAccountSessionApi(params: AccountSessionUpsertParams) {
  return requestClient.post<{ session: AccountSessionDTO }>(
    '/iam/account-session/upsert',
    params,
  );
}

/** 统计指标项（聚合字段 + 别名） */
export interface AccountSessionStatItem {
  /** 聚合方式（如 COUNT/SUM/AVG，对应后端 StatType 枚举） */
  statType: string;
  /** 参与聚合的字段（如按登录方式统计传 'loginType'） */
  field: string;
  /** 结果字段别名（作为返回 JSON 的 key，可选） */
  alias?: string;
}

/** 单组统计配置（分组维度 + 指标集合） */
export interface AccountSessionStatGroup {
  /** 聚合指标列表 */
  items: AccountSessionStatItem[];
  /** 分组字段（GroupField 结构，如 { field: 'loginType' } 或 { field: 'loginTime', function: 'date' }） */
  groupByFields: StatGroupField[];
}

/** 账号会话统计请求参数（POST /account-session/stat） */
export interface AccountSessionStatParams {
  /** 过滤：账号 ID（仅统计当前登录账号的会话） */
  accountId?: number;
  /** 统计配置（分组聚合） */
  stat: AccountSessionStatGroup;
}

/** 用户登录方式统计结果行 */
export interface AccountSessionLoginStatRow {
  /** 登录方式（groupByFields=[{ field: 'loginType' }] 时返回的分组值） */
  loginType?: string;
  /** 其余字段为各统计指标结果（未指定 alias 时由后端决定 key），统一按未知类型透传 */
  [key: string]: unknown;
}

/** 按日期分组的登录量统计结果行（groupByFields=[{ field: 'loginTime', function: 'date' }]） */
export interface AccountSessionLoginDateStatRow {
  /** 登录日期（date(loginTime) 截断后的分组值） */
  [key: string]: unknown;
}

/**
 * 账号会话统计（用户登录统计）
 * @description POST /account-session/stat，按登录方式分组统计登录次数；
 * 入参 accountId（当前登录账号）+ stat（groupByFields=[{ field: 'loginType' }]、COUNT 聚合、别名 loginTypeCount），
 * 返回每行 { loginType, loginTypeCount }
 */
export async function getAccountSessionStatApi(params: AccountSessionStatParams) {
  return requestClient.post<AccountSessionLoginStatRow[]>(
    '/iam/account-session/stat',
    params,
  );
}
