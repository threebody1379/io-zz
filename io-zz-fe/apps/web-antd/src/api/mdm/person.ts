// 人员主数据（md_person）模块接口
// 对接 mdm-server /person/**（网关前缀 /mdm，服务内路径 /person/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端从登录上下文注入
// 关键语义：
// - 暂不与 iam 用户打通：不存 user_id、不创建登录账号；组织 / 岗位为多对多，走 md_person_org / md_person_post 关联表
// - code 租户内唯一且创建后不可变，留空由发号器按 MD_PERSON 场景生成
// - mobile / email / idNo 加密存储，只支持等值查询，不纳入 keyword
// - orgIds / postIds 为全量覆盖：null 不改、空数组清空、有值全量覆盖（按数组顺序作显示顺序）
// - 其它可选字段置空用 updateNullFields（实体 Java 属性名），不传表示不修改
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  GenderType,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS, GENDER_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/mdm/person/web-options';

/** 证件类型（对应后端 Person.IdTypeEnum） */
export type PersonIdType = 'ID_CARD' | 'OTHER' | 'PASSPORT';

/** 证件类型内置兜底字典（与后端 desc 对齐） */
export const PERSON_ID_TYPE_OPTIONS: WebOption[] = [
  { code: 'ID_CARD', name: '身份证' },
  { code: 'PASSPORT', name: '护照' },
  { code: 'OTHER', name: '其他' },
];

/** 关联组织 / 岗位的精简引用（后端装配，只取展示所需字段） */
export interface PersonRefDTO {
  id?: number;
  code?: string;
  name?: string;
  status?: EnableStatus;
}

/** 人员实体 */
export interface PersonDTO extends BaseDTO {
  /** 人员编码/工号（租户内唯一，创建后不可变） */
  code?: string;
  /** 姓名 */
  name: string;
  /** 性别 */
  gender?: GenderType;
  /** 出生日期（yyyy-MM-dd） */
  birthday?: string;
  /** 手机号（加密存储；查询接口返回解密后的明文，创建账号时直接回填） */
  mobile?: string;
  /** 邮箱（加密存储；查询接口返回解密后的明文，创建账号时直接回填） */
  email?: string;
  /** 证件类型 */
  idType?: PersonIdType;
  /** 证件号码（加密存储） */
  idNo?: string;
  /** 所属组织（后端按 priority 批量装配，可多个） */
  orgs?: PersonRefDTO[];
  /** 担任岗位（后端按 priority 批量装配，可多个） */
  posts?: PersonRefDTO[];
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
}

/** 人员查询参数 */
export interface PersonQuery {
  /** 主键 ID（精确匹配） */
  id?: number;
  /** ID 集合 */
  ids?: number[];
  /** 人员编码（精确匹配） */
  code?: string;
  /** 人员编码（模糊匹配） */
  codeLike?: string;
  /** 姓名（模糊匹配） */
  nameLike?: string;
  /** 关键字：同时模糊匹配编码 / 姓名（OR） */
  keyword?: string;
  /** 性别 */
  gender?: GenderType;
  /** 证件类型 */
  idType?: PersonIdType;
  /** 所属组织 ID（任一匹配，经关联表反查） */
  orgIds?: number[];
  /** 岗位 ID（任一匹配，经关联表反查） */
  postIds?: number[];
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限（列表接口，缺省 200） */
  limitSize?: number;
}

/** 人员分页查询参数 */
export interface PersonPageQuery extends PageParams, PersonQuery {
  /** 排序，形如 ['id__DESC']；缺省由后端按 id 倒序 */
  sort?: string[];
}

/** 人员新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface PersonUpsertParams extends BaseUpsertParams {
  /** 人员编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 姓名（必填） */
  name: string;
  /** 性别（缺省 OTHER） */
  gender?: GenderType;
  /** 出生日期（yyyy-MM-dd，不能晚于今天） */
  birthday?: string;
  /** 手机号 */
  mobile?: string;
  /** 邮箱 */
  email?: string;
  /** 证件类型（缺省 ID_CARD） */
  idType?: PersonIdType;
  /** 证件号码 */
  idNo?: string;
  /** 所属组织 ID（全量覆盖：null 不改、空数组清空） */
  orgIds?: number[];
  /** 岗位 ID（全量覆盖：null 不改、空数组清空） */
  postIds?: number[];
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 需要显式置空的实体属性名，如 ['birthday', 'remark']；组织 / 岗位清空用空数组 */
  updateNullFields?: string[];
}

/** 人员字典（web-options） */
async function personWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询人员 */
export async function getPersonPageApi(params: PersonPageQuery) {
  return requestClient.post<PageResult<PersonDTO>>('/mdm/person/page', params);
}

/** 人员列表（下拉候选） */
export async function getPersonListApi(params?: PersonQuery) {
  return requestClient.post<PersonDTO[]>('/mdm/person/list', params ?? {});
}

/** 人员详情 */
export async function getPersonDetailApi(id: number) {
  return requestClient.post<PersonDTO>('/mdm/person/detail', { id });
}

/** 新增/修改人员（幂等 upsert） */
export async function upsertPersonApi(params: PersonUpsertParams) {
  return requestClient.post<{ person: PersonDTO }>('/mdm/person/upsert', params);
}

/** 性别下拉选项（web-options 缓存，含内置兜底） */
export function getPersonGenderOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, personWebOptionsApi)
    .then((groups) => (groups.genders?.length ? groups.genders : GENDER_OPTIONS))
    .catch(() => GENDER_OPTIONS);
}

/** 证件类型下拉选项（web-options 缓存，含内置兜底） */
export function getPersonIdTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, personWebOptionsApi)
    .then((groups) => (groups.idTypes?.length ? groups.idTypes : PERSON_ID_TYPE_OPTIONS))
    .catch(() => PERSON_ID_TYPE_OPTIONS);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getPersonStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, personWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
