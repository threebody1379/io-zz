// 会员（客户）模块接口
// 对接 member-server /member/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 新增/编辑不传审计字段（creator/modifier 等由后端注入，见 common.ts 审计字段规范）；
// 积分与余额已下沉到会员账户（member-account.ts），本模块不再持有金额字段。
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

/** web-options 缓存路径 */
const OPTIONS_PATH = '/member/core/web-options';

/** 会员注册来源（对应后端 Member.Source） */
export type MemberSource = 'ADMIN' | 'APP' | 'H5' | 'WEB' | 'WECHAT';

/** 关联的系统登录用户（iam 侧，needUser=true 时由后端回填） */
export interface MemberUserDTO {
  /** 用户ID */
  id?: number;
  /** 用户名（登录名） */
  accountName?: string;
  /** 昵称 */
  nickName?: string;
  /** 所属部门ID */
  orgId?: number;
}

/** 会员实体（DTO 由后端 MemberDTO 派生） */
export interface MemberDTO extends BaseDTO {
  /** 关联的系统登录用户（详情按需回填，未关联/未开启为 null） */
  user?: MemberUserDTO;
  /** 昵称 */
  nickname?: string;
  /** 手机号（加密存储，列表/详情展示为明文） */
  phone?: string;
  /** 关联的用户账号ID（iam 侧用户，未关联为 0 或缺省） */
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
  /** 会员分类ID（member_category.id，未分类为空） */
  categoryId?: number;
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
  /** 会员分类ID（精确匹配，不含下级分类） */
  categoryId?: number;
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
  /** 会员分类ID（精确匹配，不含下级分类） */
  categoryId?: number;
  /** 返回条数上限 */
  limitSize?: number;
  /** 是否回填关联用户信息（iam 侧用户，走 api 批量查询） */
  needUser?: boolean;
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
  /** 会员分类ID（不传表示不修改；清空传 updateNullFields: ['categoryId']） */
  categoryId?: number;
  /** 需要显式置空的实体属性名（Java 属性名，如 categoryId） */
  updateNullFields?: string[];
  /**
   * 是否同时创建系统登录用户（仅新增生效）
   * @description 勾选后后端按手机号在 iam 侧开通账号，用户名即手机号，初始密码一次性返回
   */
  createUser?: boolean;
  /**
   * 账号所属的 iam 应用ID（createUser=true 时必填，由前端手动选择）
   */
  appId?: number;
}

/** 会员字典（web-options） */
async function memberWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询 */
export async function getMemberPageApi(params: MemberPageQuery) {
  return requestClient.post<PageResult<MemberDTO>>('/member/core/page', params);
}

/** 列表查询（不分页，用于下拉反查） */
export async function getMemberListApi(params: MemberListQuery) {
  return requestClient.post<MemberDTO[]>('/member/core/list', params);
}

/**
 * 详情
 * @param needUser 是否让后端回填关联用户信息（用于展示登录账号，不直接展示 userId）
 */
export async function getMemberDetailApi(id: number, needUser = false) {
  return requestClient.post<MemberDTO>('/member/core/detail', { id, needUser });
}

/** 新增/修改（幂等 upsert）；新建系统登录用户时返回初始密码 */
export async function upsertMemberApi(params: MemberUpsertParams) {
  return requestClient.post<{ member: MemberDTO; rawPassword?: string }>(
    '/member/core/upsert',
    params,
  );
}

/** 会员统计聚合指标（对应后端 StatReqItem） */
export interface MemberStatItem {
  /** 结果字段别名（未指定时后端默认 统计方式_字段，如 count_id） */
  alias?: string;
  /** 是否去重统计 */
  distinct?: boolean;
  /** 参与聚合的字段（驼峰属性名，如 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN / GROUP_CONCAT / ADHOC） */
  statType: string;
}

/**
 * 会员统计请求参数（POST /member/stat）
 * @description 过滤条件与列表查询一致（只传有值字段），stat 为分组聚合配置；
 * 例如按状态统计会员量：groupByFields=[{ field: 'status' }] 配合 items=[{ statType: 'COUNT', field: 'id' }]
 */
export interface MemberStatQuery {
  /** 昵称（模糊匹配） */
  nicknameLike?: string;
  /** 手机号（精确匹配） */
  phone?: string;
  /** 注册来源 */
  source?: MemberSource;
  /** 状态 */
  status?: EnableStatus;
  /** 聚合配置（分组字段 + 指标） */
  stat: {
    /** 分组字段，不传表示不分组（返回单行） */
    groupByFields?: StatGroupField[];
    /** 聚合指标列表 */
    items: MemberStatItem[];
    /** 分组返回行数上限 */
    limit?: number;
  };
}

/** 会员统计结果行：分组字段值 + 各聚合指标值 */
export interface MemberStatRow {
  /** 状态分组值（groupByFields 含 status 时返回） */
  status?: EnableStatus;
  [key: string]: unknown;
}

/** 会员统计（分组聚合计数），返回行数组 */
export async function getMemberStatApi(params: MemberStatQuery) {
  return requestClient.post<MemberStatRow[]>('/member/core/stat', params);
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
