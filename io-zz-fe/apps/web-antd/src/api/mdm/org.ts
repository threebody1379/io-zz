// 组织架构主数据（md_org / md_post / md_org_post）模块接口
// 对接 mdm-server /org/** 与 /post/**（网关前缀 /mdm，服务内路径无 /mdm）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端从登录上下文注入
// 关键语义：
// - 组织与岗位按 tenant_id 隔离、status 启停，不物理删除；
// - orgType 区分 COMPANY 公司 / DEPARTMENT 部门；parentId + idPath 维护组织树（idPath 只读）；
// - 上级组织创建后不可修改，idPath 由后端按「分号包裹、含自身」格式维护；
// - 组织-岗位关联随 /org/upsert 的 postIds 全量覆盖：null 不修改，空数组清空；
// - 岗位分类走通用分类字典 md_category（type = POST），岗位本身不建树；
// - 类型名带 Mdm 前缀，避免与 #/api 中 iam 的 OrgDTO 等类型冲突。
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

const ORG_OPTIONS_PATH = '/mdm/org/web-options';
const POST_OPTIONS_PATH = '/mdm/post/web-options';
const ORG_BASE_PATH = '/mdm/org';
const POST_BASE_PATH = '/mdm/post';

/** 组织类型（对应后端 Org.OrgType） */
export type MdmOrgType = 'COMPANY' | 'DEPARTMENT';

/** 组织类型内置兜底字典（与后端 desc 对齐） */
export const MDM_ORG_TYPE_OPTIONS: WebOption[] = [
  { code: 'COMPANY', name: '公司' },
  { code: 'DEPARTMENT', name: '部门' },
];

/** 组织实体 */
export interface MdmOrgDTO extends BaseDTO {
  code?: string;
  name: string;
  orgType?: MdmOrgType;
  parentId?: number;
  /** 祖先 id 链（分号包裹、含自身），只读，由后端维护 */
  idPath?: string;
  priority?: number;
  mobile?: string;
  email?: string;
  address?: string;
  /** 组织主管用户 ID */
  leaderId?: number;
  /** needLeader=true 时由后端按 leaderId 装配（账号信息仍来自 iam） */
  leader?: MdmOrgLeaderDTO;
  status?: EnableStatus;
  /** needPosts=true 时装配 */
  posts?: MdmPostDTO[];
}

/** 组织主管精简账号信息 */
export interface MdmOrgLeaderDTO {
  id?: number;
  username?: string;
  nickName?: string;
}

export interface MdmOrgTreeNode extends MdmOrgDTO {
  children?: MdmOrgTreeNode[];
}

export interface MdmOrgQuery {
  id?: number;
  ids?: number[];
  code?: string;
  codeLike?: string;
  name?: string;
  nameLike?: string;
  orgType?: MdmOrgType;
  parentId?: number;
  status?: EnableStatus;
  needPosts?: boolean;
  /** 是否装配 leader 用户信息 */
  needLeader?: boolean;
  limitSize?: number;
}

export interface MdmOrgPageQuery extends MdmOrgQuery, PageParams {
  sort?: string[];
}

export interface MdmOrgTreeQuery extends MdmOrgQuery {
  rootId?: number;
  direction?: 'ASCENDANT' | 'DESCENDANTS';
}

export interface MdmOrgUpsertParams extends BaseUpsertParams {
  code?: string;
  name: string;
  orgType?: MdmOrgType;
  parentId?: null | number;
  priority?: number;
  mobile?: string;
  email?: string;
  address?: string;
  leaderId?: null | number;
  status?: EnableStatus;
  /** null 不修改，空数组清空，传入数组全量覆盖 */
  postIds?: number[];
  updateNullFields?: string[];
}

/** 岗位实体 */
export interface MdmPostDTO extends BaseDTO {
  code?: string;
  name: string;
  /** 岗位分类 ID（md_category.id，type = POST） */
  categoryId?: number;
  priority?: number;
  status?: EnableStatus;
  /** needCategory=true 时装配 */
  category?: {
    id?: number;
    name?: string;
    type?: string;
  };
}

export interface MdmPostQuery {
  id?: number;
  ids?: number[];
  code?: string;
  codeLike?: string;
  name?: string;
  nameLike?: string;
  categoryId?: number;
  status?: EnableStatus;
  keyword?: string;
  needCategory?: boolean;
  limitSize?: number;
}

export interface MdmPostPageQuery extends MdmPostQuery, PageParams {
  sort?: string[];
}

export interface MdmPostUpsertParams extends BaseUpsertParams {
  code?: string;
  name: string;
  categoryId?: null | number;
  priority?: number;
  status?: EnableStatus;
  updateNullFields?: string[];
}

async function orgWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(ORG_OPTIONS_PATH);
}

async function postWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(POST_OPTIONS_PATH);
}

export async function getMdmOrgPageApi(params: MdmOrgPageQuery) {
  return requestClient.post<PageResult<MdmOrgDTO>>(`${ORG_BASE_PATH}/page`, params);
}

export async function getMdmOrgListApi(params?: MdmOrgQuery) {
  return requestClient.post<MdmOrgDTO[]>(`${ORG_BASE_PATH}/list`, params ?? {});
}

export async function getMdmOrgTreeApi(params?: MdmOrgTreeQuery) {
  return requestClient.post<MdmOrgTreeNode[]>(`${ORG_BASE_PATH}/tree`, params ?? {});
}

export async function getMdmOrgDetailApi(id: number, params?: MdmOrgQuery) {
  return requestClient.post<MdmOrgDTO>(`${ORG_BASE_PATH}/detail`, { id, ...params });
}

export async function upsertMdmOrgApi(params: MdmOrgUpsertParams) {
  return requestClient.post<{ org: MdmOrgDTO }>(`${ORG_BASE_PATH}/upsert`, params);
}

export async function getMdmPostPageApi(params: MdmPostPageQuery) {
  return requestClient.post<PageResult<MdmPostDTO>>(`${POST_BASE_PATH}/page`, params);
}

export async function getMdmPostListApi(params?: MdmPostQuery) {
  return requestClient.post<MdmPostDTO[]>(`${POST_BASE_PATH}/list`, params ?? {});
}

export async function getMdmPostDetailApi(id: number, params?: MdmPostQuery) {
  return requestClient.post<MdmPostDTO>(`${POST_BASE_PATH}/detail`, { id, ...params });
}

export async function upsertMdmPostApi(params: MdmPostUpsertParams) {
  return requestClient.post<{ post: MdmPostDTO }>(`${POST_BASE_PATH}/upsert`, params);
}

export function getMdmOrgTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ORG_OPTIONS_PATH, orgWebOptionsApi)
    .then((groups) => (groups.orgTypes?.length ? groups.orgTypes : MDM_ORG_TYPE_OPTIONS))
    .catch(() => MDM_ORG_TYPE_OPTIONS);
}

export function getMdmOrgStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(ORG_OPTIONS_PATH, orgWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

export function getMdmPostStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(POST_OPTIONS_PATH, postWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
