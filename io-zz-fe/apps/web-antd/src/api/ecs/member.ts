// 会员（客户）模块接口
// 对接 ecs-server /member/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）；
// 积分与余额已下沉到会员账户（member-account.ts），本模块不再持有金额字段。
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
const OPTIONS_PATH = '/ecs/member/web-options';

/** 会员注册来源（对应后端 Member.Source） */
export type MemberSource = 'ADMIN' | 'APP' | 'H5' | 'WEB' | 'WECHAT';

/** 会员实体（DTO 由后端 MemberDTO 派生） */
export interface MemberDTO extends BaseDTO {
  /** 昵称 */
  nickname?: string;
  /** 手机号（加密存储，列表/详情展示为明文） */
  phone?: string;
  /** 关联的用户账号ID（uc 侧用户，未关联为 0 或缺省） */
  userId?: number;
  /** 生日（yyyy-MM-dd） */
  birthday?: string;
  /** 会员标签（自由文本，全量替换） */
  tags?: string[];
  /** 注册来源 */
  source?: MemberSource;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 所属组织名称（创建时按操作人组织冗余） */
  orgName?: string;
}

/** 会员分页查询参数（nickname 为模糊匹配） */
export interface MemberPageQuery extends PageParams {
  /** 昵称（模糊匹配） */
  nicknameLike?: string;
  /** 手机号（精确匹配，加密列确定性加密可检索） */
  phone?: string;
  /** 注册来源 */
  source?: MemberSource;
  /** 状态 */
  status?: EnableStatus;
}

/** 会员列表查询参数（不分页，后端默认 limit 200） */
export interface MemberListQuery {
  /** 批量ID */
  ids?: number[];
  /** 昵称（模糊匹配） */
  nicknameLike?: string;
  /** 手机号（精确匹配） */
  phone?: string;
  /** 关联用户账号ID */
  userId?: number;
  /** 注册来源 */
  source?: MemberSource;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 会员新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MemberUpsertParams extends BaseUpsertParams {
  nickname: string;
  phone?: string;
  /** 关联用户账号ID */
  userId?: number;
  /** 生日（yyyy-MM-dd） */
  birthday?: string;
  /** 会员标签（全量替换：null 不修改，空数组清空） */
  tags?: string[];
  /** 注册来源 */
  source?: MemberSource;
  /** 状态 */
  status?: EnableStatus;
  /**
   * 是否同时创建系统登录用户（仅新增生效）
   * @description 勾选后后端按手机号在 uc 侧开通账号，用户名即手机号，初始密码一次性返回
   */
  createUser?: boolean;
  /**
   * 账号所属的 uc 应用ID（createUser=true 时必填，由前端手动选择）
   */
  appId?: number;
}

/** 会员字典（web-options） */
async function memberWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberPageApi(params: MemberPageQuery) {
  return requestClient.post<PageResult<MemberDTO>>('/ecs/member/page', params);
}

/** 列表查询（不分页，用于下拉反查） */
export async function getMemberListApi(params: MemberListQuery) {
  return requestClient.post<MemberDTO[]>('/ecs/member/list', params);
}

/** 详情 */
export async function getMemberDetailApi(id: number) {
  return requestClient.post<MemberDTO>('/ecs/member/detail', { id });
}

/** 新增/修改（幂等 upsert）；新建系统登录用户时返回初始密码 */
export async function upsertMemberApi(params: MemberUpsertParams) {
  return requestClient.post<{ member: MemberDTO; rawPassword?: string }>(
    '/ecs/member/upsert',
    params,
  );
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 注册来源下拉选项 */
export function getMemberSourceOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberWebOptionsApi)
    .then((groups) => groups.sources ?? [])
    .catch(() => []);
}
