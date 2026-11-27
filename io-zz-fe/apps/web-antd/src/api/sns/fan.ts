// SNS 粉丝（sns_external_fan）模块接口
// 对接 sns-server /fan/**（网关前缀 /sns，本地代理 /api/sns → http://localhost:8101）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入。
//
// 关键契约：
// - 粉丝数据仅由平台同步产生，不提供手工新增 / 修改；
// - 定时同步只新增、不改状态；关注 / 取关由平台事件入口维护；
// - /fan/sync 单页拉取，返回 nextCursor / hasMore，由调用方按需继续。
import type {
  BaseDTO,
  PageParams,
  PageResult,
  WebOption,
} from '../common';

import { requestClient } from '#/api/request';

import { getSnsAccountPlatformOptions } from './account';

/** 平台大类（对应后端 Account.Platform） */
export type SnsFanPlatform = 'WECHAT' | 'XIAOHONGSHU';

/** 粉丝关注状态（对应后端 Fan.FollowStatus） */
export type SnsFanStatus = 'FOLLOWED' | 'UNFOLLOWED';

/** 关注状态兜底字典（后端 /fan 暂无 web-options） */
export const SNS_FAN_STATUS_OPTIONS: WebOption[] = [
  { code: 'FOLLOWED', name: '已关注' },
  { code: 'UNFOLLOWED', name: '已取关' },
];

/** SNS 粉丝实体 */
export interface SnsFanDTO extends BaseDTO {
  /** 平台大类 */
  platform?: SnsFanPlatform;
  /** 所属账号 sns_external_account.id */
  accountId?: number;
  /** 平台粉丝 ID（微信 openid / 小红书 userId） */
  platformFanId?: string;
  /** 跨平台统一 ID（微信 unionid） */
  unionId?: string;
  /** 昵称（拉取时快照） */
  nickname?: string;
  /** 头像地址 */
  avatarUrl?: string;
  /** 关注时间（平台返回时写入） */
  followTime?: string;
  /** 关注状态 */
  status?: SnsFanStatus;
}

/** 分页查询参数 */
export interface SnsFanPageQuery extends PageParams {
  id?: number;
  /** 所属账号（精确匹配） */
  accountId?: number;
  /** 平台（精确匹配） */
  platform?: SnsFanPlatform;
  /** 平台粉丝 ID（精确匹配） */
  platformFanId?: string;
  /** 跨平台统一 ID（精确匹配） */
  unionId?: string;
  /** 关注状态（精确匹配） */
  status?: SnsFanStatus;
  /** 昵称（模糊匹配） */
  nicknameLike?: string;
  /** 排序，形如 id__DESC；缺省后端按 id DESC */
  sort?: string[];
}

/** 同步粉丝请求 */
export interface SnsFanSyncParams {
  accountId: number;
  /** 平台游标；首页不传 */
  cursor?: string;
  /** 单次拉取条数 */
  size?: number;
}

/** 同步粉丝结果 */
export interface SnsFanSyncResult {
  accountId?: number;
  platform?: SnsFanPlatform;
  /** 本页拉到的粉丝数 */
  fetched?: number;
  /** 本页实际新增落库数 */
  inserted?: number;
  nextCursor?: string;
  hasMore?: boolean;
}

/** 平台下拉（复用账号域，避免两处枚举漂移） */
export function getSnsFanPlatformOptions() {
  return getSnsAccountPlatformOptions();
}

/** 分页查询粉丝 */
export async function getSnsFanPageApi(params: SnsFanPageQuery) {
  return requestClient.post<PageResult<SnsFanDTO>>('/sns/fan/page', params);
}

/** 粉丝详情（后端 detail 复用 list 的过滤条件，按 id 取首条） */
export async function getSnsFanDetailApi(id: number) {
  return requestClient.post<SnsFanDTO>('/sns/fan/detail', { id });
}

/** 从平台同步一页粉丝 */
export async function syncSnsFansApi(params: SnsFanSyncParams) {
  return requestClient.post<SnsFanSyncResult>('/sns/fan/sync', params);
}
