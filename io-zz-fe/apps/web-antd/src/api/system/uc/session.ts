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
 * 用户会话（用户登录日志）模块接口
 * @description 对接 uc-server /user-session/**（sso 模块，实体 uc_user_session，
 * 记录用户登录/刷新 token 的设备与时间，刷新时沿用同一条会话）：
 * - 会话由登录/刷新流程自动产生，管理端只读查询，支持强制退出：
 *   POST /user-session/upsert 传 { id, status: 'LOGGED_OUT' }，将 LOGGED_IN 更新为
 *   LOGGED_OUT（后端仅支持该状态，不支持人工新增 LOGGED_IN 会话）
 * - 查询以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）；
 *   username/appName 精确匹配走 username/appName，模糊匹配传 usernameLike/appNameLike（LIKE）
 * - /user-session/web-options 返回 { sessionStatuses, loginTypes, loginOss } 三组字典
 * - 审计字段规范同 common.ts：更新请求只传 id/status，其余字段由后端处理
 */

/** web-options 缓存路径 */
const SESSION_OPTIONS_PATH = '/uc/user-session/web-options';

/** 会话状态（对应后端 UserSession.Status） */
export type SessionStatus = 'LOGGED_IN' | 'LOGGED_OUT';

/** 会话实体/DTO（POST /user-session/page、/user-session/detail 返回记录） */
export interface SessionDTO extends BaseDTO {
  /** 所属应用 ID（登录时按 appCode 解析，落库快照） */
  appId?: number;
  /** 应用名称（登录时快照） */
  appName?: string;
  /** 用户 ID */
  userId?: number;
  /** 用户名 */
  username?: string;
  /** 会话状态（LOGGED_IN 已登录 / LOGGED_OUT 已退出） */
  status?: SessionStatus;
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

/** 会话分页查询参数（对应后端 UserSessionService.PageReq） */
export interface SessionPageQuery extends PageParams {
  /** 会话 ID */
  id?: number;
  /** 应用名称（精确匹配） */
  appName?: string;
  /** 应用名称（模糊匹配） */
  appNameLike?: string;
  /** 用户 ID（精确匹配） */
  userId?: number;
  /** 用户名（精确匹配） */
  username?: string;
  /** 用户名（模糊匹配） */
  usernameLike?: string;
  /** 会话状态（LOGGED_IN / LOGGED_OUT） */
  status?: SessionStatus;
  /** 登录方式 */
  loginType?: AppLoginType;
  /** 登录平台 */
  loginOs?: AppOs;
  /** 排序（如 ["loginTime__DESC"]，不传后端默认 id__DESC） */
  sort?: string[];
}

/** 会话更新参数（强制退出） */
export interface SessionUpsertParams {
  /** 会话 ID */
  id: number;
  /** 目标状态：后端仅支持 LOGGED_OUT（强制退出） */
  status: Extract<SessionStatus, 'LOGGED_OUT'>;
}

/** 会话状态内置兜底字典（label 与后端 UserSession.Status 的 desc 一致） */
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
 * @description POST /user-session/web-options，返回 { sessionStatuses, loginTypes, loginOss }
 */
async function sessionWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(SESSION_OPTIONS_PATH);
}

/** 会话状态下拉选项（/user-session/web-options sessionStatuses，失败用内置字典兜底） */
export function getSessionStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SESSION_OPTIONS_PATH, sessionWebOptionsApi)
    .then((groups) =>
      groups.sessionStatuses?.length
        ? groups.sessionStatuses
        : SESSION_STATUS_OPTIONS,
    )
    .catch(() => SESSION_STATUS_OPTIONS);
}

/** 登录方式下拉选项（/user-session/web-options loginTypes，失败用内置字典兜底） */
export function getSessionLoginTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SESSION_OPTIONS_PATH, sessionWebOptionsApi)
    .then((groups) =>
      groups.loginTypes?.length ? groups.loginTypes : APP_LOGIN_TYPE_OPTIONS,
    )
    .catch(() => APP_LOGIN_TYPE_OPTIONS);
}

/** 登录平台下拉选项（/user-session/web-options loginOss，失败用内置字典兜底） */
export function getSessionLoginOsOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SESSION_OPTIONS_PATH, sessionWebOptionsApi)
    .then((groups) =>
      groups.loginOss?.length ? groups.loginOss : SESSION_LOGIN_OS_OPTIONS,
    )
    .catch(() => SESSION_LOGIN_OS_OPTIONS);
}

/**
 * 会话分页查询（用户登录日志列表）
 * @description POST /user-session/page；空字段一律不传（空字符串会触发后端参数校验失败）
 */
export async function getSessionPageApi(params: SessionPageQuery) {
  return requestClient.post<PageResult<SessionDTO>>(
    '/uc/user-session/page',
    params,
  );
}

/**
 * 会话详情（用户登录日志详情）
 * @description POST /user-session/detail，返回单条 SessionDTO
 */
export async function getSessionDetailApi(id: number) {
  return requestClient.post<SessionDTO>('/uc/user-session/detail', { id });
}

/**
 * 更新会话（强制退出/下线）
 * @description POST /user-session/upsert：传 { id, status: 'LOGGED_OUT' }，
 * 将 LOGGED_IN 会话强制更新为 LOGGED_OUT；请求体仅含 id/status，其余字段由后端处理
 */
export async function upsertSessionApi(params: SessionUpsertParams) {
  return requestClient.post<{ session: SessionDTO }>(
    '/uc/user-session/upsert',
    params,
  );
}

/** 统计指标项（聚合字段 + 别名） */
export interface SessionStatItem {
  /** 聚合方式（如 COUNT/SUM/AVG，对应后端 StatType 枚举） */
  statType: string;
  /** 参与聚合的字段（如按登录方式统计传 'loginType'） */
  field: string;
  /** 结果字段别名（作为返回 JSON 的 key，可选） */
  alias?: string;
}

/** 单组统计配置（分组维度 + 指标集合） */
export interface SessionStatGroup {
  /** 聚合指标列表 */
  items: SessionStatItem[];
  /** 分组字段（GroupField 结构，如 { field: 'loginType' } 或 { field: 'loginTime', function: 'date' }） */
  groupByFields: StatGroupField[];
}

/** 用户会话统计请求参数（POST /user-session/stat） */
export interface SessionStatParams {
  /** 过滤：用户 ID（仅统计当前登录用户的会话） */
  userId?: number;
  /** 统计配置（分组聚合） */
  stat: SessionStatGroup;
}

/** 用户登录方式统计结果行 */
export interface SessionLoginStatRow {
  /** 登录方式（groupByFields=[{ field: 'loginType' }] 时返回的分组值） */
  loginType?: string;
  /** 其余字段为各统计指标结果（未指定 alias 时由后端决定 key），统一按未知类型透传 */
  [key: string]: unknown;
}

/** 按日期分组的登录量统计结果行（groupByFields=[{ field: 'loginTime', function: 'date' }]） */
export interface SessionLoginDateStatRow {
  /** 登录日期（date(loginTime) 截断后的分组值） */
  [key: string]: unknown;
}

/**
 * 用户会话统计（用户登录统计）
 * @description POST /user-session/stat，按登录方式分组统计登录次数；
 * 入参 userId（当前登录用户）+ stat（groupByFields=[{ field: 'loginType' }]、COUNT 聚合、别名 loginTypeCount），
 * 返回每行 { loginType, loginTypeCount }
 */
export async function getSessionStatApi(params: SessionStatParams) {
  return requestClient.post<SessionLoginStatRow[]>(
    '/uc/user-session/stat',
    params,
  );
}
