// 会员（客户）模块接口
// 对接 ecs-server /ecs/member/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';
import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/member/web-options';

/** 会员实体 */
export interface MemberDTO extends BaseDTO {
  /** 昵称 */
  nickname: string;
  /** 手机号（加密存储，列表展示为明文） */
  phone?: string;
  /** 会员等级（0 表示普通会员） */
  level?: number;
  /** 积分 */
  points?: number;
  /** 账户余额 */
  balance?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 会员分页查询参数 */
export interface MemberPageQuery extends PageParams {
  /** 昵称（模糊匹配） */
  nickname?: string;
  /** 手机号（精确匹配） */
  phone?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 会员新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MemberUpsertParams extends BaseUpsertParams {
  nickname: string;
  phone: string;
  level?: number;
  points?: number;
  balance?: number;
  status: EnableStatus;
}

/** 会员字典（web-options） */
async function memberWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberPageApi(params: MemberPageQuery) {
  return requestClient.post<PageResult<MemberDTO>>('/ecs/member/page', params);
}

/** 详情 */
export async function getMemberDetailApi(id: number) {
  return requestClient.post<MemberDTO>('/ecs/member/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertMemberApi(params: MemberUpsertParams) {
  return requestClient.post<{ member: MemberDTO }>('/ecs/member/upsert', params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 特性位下拉选项 */
export function getMemberFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberWebOptionsApi)
    .then((groups) => groups.features ?? [])
    .catch(() => []);
}
