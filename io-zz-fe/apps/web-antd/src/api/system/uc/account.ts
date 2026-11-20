import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  GenderType,
  PageParams,
  PageResult,
  StatGroupField,
  WebOption,
  WebOptionGroup,
} from '../../common';

import type { RoleDTO } from './role';

import type { UserInfo } from '@vben/types';

import { requestClient } from '#/api/request';

import { cachedWebOptions, GENDER_OPTIONS } from '../../common';

/** 账号关联对象类型：目前仅主数据人员，后续可扩展会员中心等外部用户主体 */
export type AccountRefType = 'MDM_PERSON';

/**
 * 账号（Account）模块查询接口
 * @description 对接 uc-server /account/**（实体 uc_account）：
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传
 *   （空字符串会触发参数校验失败，与 post/role 模块约定一致）
 * - accountName/email/phone 等为精确匹配；orgId 为部门过滤：
 *   传入部门 ID，仅返回直属部门（实线部门）等于该 ID 的用户；
 *   用户管理页点击左侧机构树时传 点击机构.id
 * - 岗位/角色明细默认不返回，需传 needPosts/needRoles
 * - 分页排序 sort 形如 ["id__DESC"]，不传默认 id__DESC
 * - 账号详情走 POST /account/detail：ListReq 结构（传 { id }），
 *   needPosts/needRoles 保留兼容，人员/部门/岗位始终从主数据装配到 person/posts；
 * - 账号新增/编辑走 POST /account/upsert：带 id 更新，不带 id 新增；
 *   新增必填 accountName/appId/refId（同应用下 accountName 唯一）；
 *   编辑时 password 留空表示不修改；
 *   姓名/性别/部门/岗位由人员主数据维护，账号只提交 refId；头像由个人中心维护；
 *   roleIds 全量覆盖：调用方固定携带，传空数组即清空对应关系
 * - 账号量统计走 POST /account/stat：请求体为「过滤条件 + stat 聚合配置」，
 *   过滤字段（appId/orgId/status/accountName 等）取值语义与 AccountPageQuery 一致，
 *   stat 为分组聚合配置（groupByFields + items），用法同 /account-session/stat
 * - 用户导出走 POST /account/export/async：请求体为 ListReq（过滤条件，不含分页），
 *   接口立即返回（不阻塞下载），后台生成文件，请到「下载中心」查看
 */

/** 主数据组织 / 岗位精简引用 */
export interface PersonRefDTO {
  id?: number;
  code?: string;
  name?: string;
}

/** 主数据人员信息（uc 仅存 refId，其余字段由 /person/list 装配，只读） */
export interface PersonDTO {
  id?: number;
  code?: string;
  name?: string;
  gender?: GenderType;
  orgs?: PersonRefDTO[];
  posts?: PersonRefDTO[];
}

/** 用户实体/DTO（POST /account/page 返回记录） */
export interface AccountDTO extends BaseDTO {
  /** 用户名 */
  accountName: string;
  /** 关联对象类型 */
  refType?: AccountRefType;
  /** 关联对象 ID（refType = MDM_PERSON 时为 md_person.id） */
  refId?: number;
  /** 姓名（来自人员主数据，只读） */
  nickName?: string;
  /** 性别（来自人员主数据，只读） */
  gender?: GenderType;
  /** 头像（账号资料，由个人中心维护） */
  avatar?: string;
  /** 邮箱（登录标识，账号字段） */
  email?: string;
  /** 手机号（登录标识，账号字段） */
  phone?: string;
  /** 所属应用 ID（一个用户在一个应用下唯一） */
  appId?: number;
  /** 所属部门 ID（来自人员主数据首个组织，只读） */
  orgId?: number;
  /** 状态（EnableEnum：启用/禁用） */
  status?: EnableStatus;
  /** 人员主数据完整信息（只读） */
  person?: PersonDTO;
  /** 角色列表（needRoles=true 时返回） */
  roles?: RoleDTO[];
  /** 岗位列表（来自人员主数据，只读） */
  posts?: PersonRefDTO[];
}

/** 账号分页查询参数（对应后端 AccountService.PageReq） */
export interface AccountPageQuery extends PageParams {
  /** 用户 ID */
  id?: number;
  /** 用户 ID 集合（IN 查询） */
  ids?: number[];
  /** 用户名（精确匹配） */
  accountName?: string;
  /** 关联对象类型（精确匹配） */
  refType?: AccountRefType;
  /** 关联对象 ID（精确匹配） */
  refId?: number;
  /** 人员姓名（经主数据人员查询后收敛账号） */
  nickName?: string;
  /** 搜索关键字：账号名模糊匹配，或主数据人员编码/姓名匹配（人员选择器搜索用） */
  keyNo?: string;
  /** 性别（GenderEnum） */
  gender?: GenderType;
  /** 邮箱（精确匹配） */
  email?: string;
  /** 手机号（精确匹配） */
  phone?: string;
  /** 所属应用 ID */
  appId?: number;
  /**
   * 部门过滤：经主数据人员的组织关联反查账号；
   * 用户管理页点击左侧机构树节点时传 节点.id
   */
  orgId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否携带角色列表（roles） */
  needRoles?: boolean;
  /** 兼容旧调用方：岗位现在始终由人员主数据装配，该开关已不生效 */
  needPosts?: boolean;
  /** 排序（如 ["id__DESC"]，不传后端默认 id__DESC） */
  sort?: string[];
}

/**
 * 用户新增/修改参数
 * @description 对应 POST /account/upsert 请求体（UpsertReq）：
 * - 仅业务字段 + 可选 id；审计字段一律不传（由后端从登录上下文注入）
 * - 新增必填 accountName/appId/password（同应用下 accountName 唯一）
 * - 编辑传 id；password 留空表示不修改；accountName 建议不可变（登录账号）
 * - refId 关联人员主数据；姓名/性别/部门/岗位由人员主数据维护，不在此提交；头像由个人中心维护
 * - roleIds 全量覆盖：传空数组即清空对应关系
 * - 空字符串会触发后端参数校验失败，字符串字段仅传有值内容
 */
export interface AccountUpsertParams extends BaseUpsertParams {
  /** 所属应用 ID（新增必填；编辑不允许变更） */
  appId?: number;
  /**
   * 用户名（登录账号，同应用下唯一）
   * @description 新增必填；编辑/重置场景仅传 id 时无需携带（后端按 id 定位用户）
   */
  accountName?: string;
  /**
   * 密码
   * @description 新增时由后端生成（前端不收集，生成的明文经 rawPassword 一次性回显）；
   * 重置密码同样由后端生成，前端仅传 id 触发；故此处为可选
   */
  password?: string;
  /**
   * 重置密码标记
   * @description 重置密码场景必传 true，由后端生成新密码并经 rawPassword 一次性回显；
   * 新增/普通编辑不传此字段
   */
  resetPassword?: boolean;
  /** 关联对象类型；不传默认 MDM_PERSON */
  refType?: AccountRefType;
  /** 关联对象 ID（refType = MDM_PERSON 时为 md_person.id） */
  refId?: number;
  /** 邮箱（登录标识） */
  email?: string;
  /** 手机号（登录标识） */
  phone?: string;
  /** 角色 ID 集合（全量替换，空数组清空） */
  roleIds?: number[];
  /** 状态（EnableEnum），不传默认启用 */
  status?: EnableStatus;
}

/** web-options 缓存路径 */
const ACCOUNT_OPTIONS_PATH = '/uc/account/web-options';

/**
 * 用户字典（web-options）
 * @description POST /account/web-options，返回 { genders: [...] }。
 * 后端统一信封 { code, msg, data } 由请求层剥离，requestClient.post 直接返回 data 内的业务载荷
 */
async function accountWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(ACCOUNT_OPTIONS_PATH);
}

/**
 * 用户性别下拉选项
 * @description 优先取 /account/web-options genders（已缓存）；
 * 接口不可用或未返回时，使用内置字典兜底
 */
export function getAccountGenderOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ACCOUNT_OPTIONS_PATH, accountWebOptionsApi)
    .then((groups) =>
      groups.genders?.length ? groups.genders : GENDER_OPTIONS,
    )
    .catch(() => GENDER_OPTIONS);
}

/**
 * 账号分页查询
 * @description POST /account/page；空字段一律不传（空字符串/空数组会触发后端参数校验失败），
 * 机构过滤由 orgId 承担（直属部门精确匹配）
 */
export async function getAccountPageApi(params: AccountPageQuery) {
  return requestClient.post<PageResult<AccountDTO>>('/uc/account/page', params);
}

/** 账号列表查询参数（对应后端 AccountService.ListReq，不分页） */
export interface AccountListQuery extends Omit<
  AccountPageQuery,
  'page' | 'pageSize' | 'sort'
> {}

/**
 * 账号列表查询（不分页，limit 默认 200）
 * @description POST /uc/account/list；orgId 为直属部门精确过滤（部门主管候选等场景用）
 */
export async function getAccountListApi(params: AccountListQuery) {
  return requestClient.post<AccountDTO[]>('/uc/account/list', params);
}

/**
 * 用户导出查询参数（POST /account/export/async，对应后端 ListReq）
 * @description 过滤字段语义与 AccountPageQuery 一致，但不带分页参数：
 * 按当前过滤条件全量导出，不受页码/每页条数影响；
 * 空字符串/空数组会触发后端参数校验失败，仅传有值字段
 */
export interface AccountExportQuery extends Omit<
  AccountPageQuery,
  'page' | 'pageSize' | 'sort'
> {
  /** 是否携带直属机构明细（导出「所属机构」列需要） */
  needOrg?: boolean;
}

/**
 * 异步导出用户（任务提交）
 * @description POST /uc/account/export/async：请求体为 ListReq 过滤条件（不含分页），
 * 接口立即返回、不阻塞下载；导出任务在后台生成，成功后请到「下载中心」查看/下载。
 * 走统一信封，校验失败等由请求层拦截器统一提示，无需本函数额外处理
 */
export async function exportAccountApi(params: AccountExportQuery): Promise<void> {
  await requestClient.post('/uc/account/export/async', params);
}

/** 统计指标项（聚合方式 + 参与聚合的字段 + 结果别名） */
export interface AccountStatItem {
  /** 结果字段别名（作为返回 JSON 的 key，建议显式指定便于前端取值） */
  alias?: string;
  /** 参与聚合的字段（如按用户主键计数传 'id'） */
  field: string;
  /** 聚合方式（COUNT / SUM / AVG / MAX / MIN，对应后端 StatType 枚举） */
  statType: string;
}

/** 单组统计配置（分组字段 + 指标集合） */
export interface AccountStatGroup {
  /** 分组字段（GroupField 结构，如 { field: 'status' } 或 { field: 'loginTime', function: 'date' }） */
  groupByFields: StatGroupField[];
  /** 聚合指标列表 */
  items: AccountStatItem[];
}

/**
 * 用户统计请求参数（POST /account/stat）
 * @description 对应后端 StatReq：过滤条件 + stat 聚合配置
 * - 过滤字段取值语义与 AccountPageQuery 一致（精确匹配 / orgId 仅统计直属部门用户）
 * - 空字符串会触发后端参数校验失败，过滤字段仅传有值内容
 * - stat 为分组聚合配置，与 /account-session/stat 用法一致
 */
export interface AccountStatParams {
  /** 所属应用 ID */
  appId?: number;
  /** 性别（GenderEnum） */
  gender?: GenderType;
  /** 用户 ID 集合（IN 查询） */
  ids?: number[];
  /** 部门 ID：经主数据人员的组织关联反查账号后统计 */
  orgId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 统计配置（分组字段 + 聚合指标） */
  stat: AccountStatGroup;
  /** 用户名（精确匹配） */
  accountName?: string;
}

/** 用户统计结果行：分组字段值 + 各聚合指标值（未指定 alias 时 key 由后端决定） */
export interface AccountStatRow {
  [key: string]: unknown;
}

/**
 * 账号量统计（分组聚合计数）
 * @description POST /account/stat，返回按 groupByFields 分组、items 逐项聚合后的行数组；
 * 例如按状态统计用户量：stat.groupByFields=[{ field: 'status' }]、
 * items=[{ statType: 'COUNT', field: 'id', alias: 'userCount' }]，
 * 返回形如 [{ status: 'ENABLE', userCount: n }, { status: 'DISABLE', userCount: m }]
 */
export async function getAccountStatApi(params: AccountStatParams) {
  return requestClient.post<AccountStatRow[]>('/uc/account/stat', params);
}

/**
 * 账号详情
 * @description POST /account/detail（ListReq 结构）；默认携带
 * needPosts/needRoles，返回岗位/角色明细；直属部门以单值 orgId 返回，
 * 供详情展示与编辑回填使用（机构名称由前端按机构树映射）
 */
export async function getAccountDetailApi(id: number) {
  return requestClient.post<AccountDTO>('/uc/account/detail', {
    id,
    needPosts: true,
    needRoles: true,
  });
}

/**
 * 新增/修改账号返回结果
 * @description POST /account/upsert 的响应体；当本次操作涉及密码生成/重置时，
 * 后端返回一次性 rawPassword（明文初始密码），前端需提示用户妥善转交，关闭后不可再查；
 * 无密码变更（如仅修改昵称/状态）时不返回该字段
 */
export interface AccountUpsertResult {
  /** 操作后的账号实体 */
  account: AccountDTO;
  /** 一次性初始/重置密码（仅在新增/重置密码且后端生成或回显时返回；关闭提示后不可再查） */
  rawPassword?: string;
}

/**
 * 新增/修改用户（幂等 upsert）
 * @description POST /account/upsert：带 id 更新，不带 id 新增；
 * refId 关联人员主数据，姓名/部门/岗位不在账号侧维护；roleIds 全量覆盖（空数组清空）；
 * 请求体仅含业务字段，审计字段由后端注入；
 * 返回值见 AccountUpsertResult（含可选的 rawPassword，需前端提示）
 */
export async function upsertAccountApi(params: AccountUpsertParams) {
  return requestClient.post<AccountUpsertResult>('/uc/account/upsert', params);
}

/**
 * uc-server /mine 返回的当前登录用户信息
 * @description /mine 返回 AccountDTO 结构（含 email/phone/gender/status/roles/posts 等可展示字段），
 * org 为后端附带返回的直属机构对象（个人中心展示机构名称直接用，无需前端机构树反查）
 */
export interface MineAccountDTO extends AccountDTO {
  /** 直属机构（未分配机构时为 null/缺省） */
  org?: null | { id?: number; name?: string };
}

/**
 * 获取当前登录用户原始信息
 * @description 请求 POST /mine；个人中心「基本设置」等展示场景直接消费原始字段
 */
export async function getMineUserApi() {
  return requestClient.post<MineAccountDTO>('/uc/mine');
}

/**
 * 获取当前登录用户信息
 * @description 基于 POST /mine 结果，将后端字段映射为 vben 的 UserInfo 结构
 */
export async function getUserInfoApi() {
  const user = await getMineUserApi();

  const userInfo: UserInfo = {
    avatar: user.avatar ?? '',
    desc: '',
    homePath: '',
    realName: user.nickName || user.accountName,
    roles: user.roles?.map((item) => item.code) ?? [],
    token: '',
    userId: String(user.id),
    username: user.accountName,
  };

  return userInfo;
}

/** 个人资料修改动作（后端按 action 区分修改类型） */
export type ProfileUpdateAction =
  | 'UPDATE_BASIC'
  | 'UPDATE_EMAIL'
  | 'UPDATE_PASSWORD'
  | 'UPDATE_PHONE';

/** 账号类修改动作（邮箱/手机号，需先下发验证码） */
export type ProfileContactAction = Extract<
  ProfileUpdateAction,
  'UPDATE_EMAIL' | 'UPDATE_PHONE'
>;

/**
 * 发送账号修改验证码参数
 * @description 邮箱/手机号二选一，需与 action 对应
 */
export interface SendProfileEnsureParams {
  /** 修改动作 */
  action: ProfileContactAction;
  /** 新邮箱（action=UPDATE_EMAIL 时传） */
  email?: string;
  /** 新手机号（action=UPDATE_PHONE 时传） */
  phone?: string;
}

/**
 * 发送账号修改验证码（邮箱/手机号）
 * @description 请求 POST /mine/profile/update/ensure；后端向目标邮箱/手机号下发验证码，
 * 前端应同步进入倒计时，避免重复发送
 */
export async function sendProfileEnsureApi(params: SendProfileEnsureParams) {
  const payload: Record<string, undefined | string> = {
    action: params.action,
    ...(params.action === 'UPDATE_EMAIL'
      ? { email: params.email?.trim() }
      : { phone: params.phone?.trim() }),
  };
  return requestClient.post('/uc/mine/profile/update/ensure', payload);
}

/**
 * 账号修改参数（邮箱/手机号）
 * @description code 为 /mine/profile/update/ensure 下发到新邮箱/手机号的验证码
 */
export interface UpdateMineContactParams {
  /** 修改动作 */
  action: ProfileContactAction;
  /** 验证码 */
  code: string;
  /** 新邮箱（action=UPDATE_EMAIL 时传） */
  email?: string;
  /** 新手机号（action=UPDATE_PHONE 时传） */
  phone?: string;
}

/**
 * 修改当前登录用户邮箱/手机号
 * @description 请求 POST /mine/profile/update；action 为 UPDATE_EMAIL / UPDATE_PHONE，
 * 并携带对应的新邮箱/手机号与验证码
 */
export async function updateMineContactApi(params: UpdateMineContactParams) {
  const payload: Record<string, undefined | string> = {
    action: params.action,
    code: params.code.trim(),
    ...(params.action === 'UPDATE_EMAIL'
      ? { email: params.email?.trim() }
      : { phone: params.phone?.trim() }),
  };
  return requestClient.post('/uc/mine/profile/update', payload);
}

/** 密码修改请求体（对应后端 ProfileUpdateReq） */
interface UpdateMinePasswordReq {
  /** 修改动作，密码修改固定 UPDATE_PASSWORD */
  action: ProfileUpdateAction;
  /** 新密码 */
  newPassword: string;
  /** 旧密码（当前登录密码） */
  oldPassword: string;
}

/**
 * 密码修改参数
 * @description 旧密码为当前登录密码，新密码为待设置密码
 */
export interface UpdateMinePasswordParams {
  /** 新密码 */
  newPassword: string;
  /** 旧密码（当前登录密码） */
  oldPassword: string;
}

/**
 * 修改当前登录用户密码
 * @description 请求 POST /mine/profile/update，action 固定 UPDATE_PASSWORD；
 * oldPassword 为当前登录密码，newPassword 为新密码，二者均必填（长度至少 1，
 * 其余强度策略由后端校验，失败时返回业务错误码，如旧密码不正确）
 */
export async function updateMinePasswordApi(params: UpdateMinePasswordParams) {
  const payload: UpdateMinePasswordReq = {
    action: 'UPDATE_PASSWORD',
    newPassword: params.newPassword,
    oldPassword: params.oldPassword,
  };
  return requestClient.post('/uc/mine/profile/update', payload);
}

/** 基本信息修改请求体（对应后端 ProfileUpdateReq） */
interface UpdateMineProfileReq {
  /** 修改动作，基本信息修改固定 UPDATE_BASIC */
  action: ProfileUpdateAction;
  /** 头像（OSS 访问 URL） */
  avatar?: string;
  /** 性别（GenderEnum） */
  gender?: GenderType;
  /** 昵称 */
  nickName?: string;
}

/**
 * 基本信息修改参数
 * @description 仅承载个人中心可编辑字段（昵称/性别/头像）
 */
export interface UpdateMineBasicParams {
  /** 头像（OSS 访问 URL，由文件上传组件上传后回填） */
  avatar?: string;
  /** 性别（GenderEnum：FEMALE/MALE/OTHER） */
  gender?: GenderType;
  /** 昵称 */
  nickName?: string;
}

/**
 * 修改当前登录用户基本信息（昵称/性别/头像）
 * @description 请求 POST /mine/profile/update，action 固定 UPDATE_BASIC；
 * 头像需先经文件上传组件上传拿到访问 URL 再提交；
 * 昵称去首尾空白，空值字段不传（空字符串会触发后端参数校验失败），表示不修改该字段
 */
export async function updateMineBasicApi(params: UpdateMineBasicParams) {
  const payload: UpdateMineProfileReq = { action: 'UPDATE_BASIC' };
  const nickName = params.nickName?.trim();
  if (nickName) {
    payload.nickName = nickName;
  }
  if (params.gender) {
    payload.gender = params.gender;
  }
  const avatar = params.avatar?.trim();
  if (avatar) {
    payload.avatar = avatar;
  }
  return requestClient.post('/uc/mine/profile/update', payload);
}
