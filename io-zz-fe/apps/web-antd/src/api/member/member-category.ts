// 会员分类模块接口
// 对接 member-server /member/category/**（网关前缀 /member）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入
// 关键语义：树形基础数据，parentId 指向上级（根节点为空），idPath 由后端维护；
// 上级分类创建后不可修改；禁用前校验启用子分类与启用的会员引用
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

const OPTIONS_PATH = '/member/category/web-options';
const BASE_PATH = '/member/category';

export interface MemberCategoryDTO extends BaseDTO {
  code?: string;
  name: string;
  parentId?: number;
  idPath?: string;
  priority?: number;
  status?: EnableStatus;
}

export interface MemberCategoryTreeNode extends MemberCategoryDTO {
  children?: MemberCategoryTreeNode[];
}

export interface MemberCategoryQuery {
  id?: number;
  ids?: number[];
  code?: string;
  nameLike?: string;
  parentId?: number;
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name（OR） */
  keyword?: string;
  limitSize?: number;
}

export interface MemberCategoryPageQuery extends MemberCategoryQuery, PageParams {
  sort?: string[];
}

export interface MemberCategoryTreeQuery extends MemberCategoryQuery {
  rootId?: number;
  direction?: 'ASCENDANT' | 'DESCENDANTS';
}

export interface MemberCategoryUpsertParams extends BaseUpsertParams {
  code?: string;
  name: string;
  /** 新增下级时传；创建后不可修改，编辑不提交 */
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
}

async function memberCategoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

export async function getMemberCategoryPageApi(params: MemberCategoryPageQuery) {
  return requestClient.post<PageResult<MemberCategoryDTO>>(`${BASE_PATH}/page`, params);
}

export async function getMemberCategoryListApi(params?: MemberCategoryQuery) {
  return requestClient.post<MemberCategoryDTO[]>(`${BASE_PATH}/list`, params ?? {});
}

export async function getMemberCategoryTreeApi(params?: MemberCategoryTreeQuery) {
  return requestClient.post<MemberCategoryTreeNode[]>(`${BASE_PATH}/tree`, params ?? {});
}

export async function getMemberCategoryDetailApi(id: number) {
  return requestClient.post<MemberCategoryDTO>(`${BASE_PATH}/detail`, { id });
}

export async function upsertMemberCategoryApi(params: MemberCategoryUpsertParams) {
  return requestClient.post<{ category: MemberCategoryDTO }>(`${BASE_PATH}/upsert`, params);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMemberCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, memberCategoryWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
