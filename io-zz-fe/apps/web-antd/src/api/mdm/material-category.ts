// 物料分类（md_material_category）模块接口
// 对接 mdm-server /material-category/**（网关前缀 /mdm，服务内路径 /material-category/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：树形基础数据，parentId 指向上级（根节点为空），idPath 由后端维护；
// 上级分类创建后不可修改（编辑态禁用且不提交）；分类-属性绑定随 upsert 全量覆盖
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
const OPTIONS_PATH = '/mdm/material-category/web-options';

/**
 * 分类-属性绑定
 * @description 未绑定分类的属性全局可用；绑定后在该分类及子树生效。
 * isRequired 为空表示继承属性定义上的必填设置，只有显式 false 才覆盖为「非必填」
 */
export interface MaterialCategoryAttrInput {
  /** 绑定行 ID：修改时透传，新增不传 */
  id?: number;
  /** 属性定义 ID */
  attrId: number;
  /** 覆盖属性在本分类下的必填设置（空 = 继承） */
  isRequired?: boolean | null;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
}

/** 物料分类实体 */
export interface MaterialCategoryDTO extends BaseDTO {
  /** 分类编码（租户内唯一，创建后不可变，新增可留空由发号器生成） */
  code?: string;
  /** 分类名称 */
  name: string;
  /** 上级分类 ID，根节点为空 */
  parentId?: number;
  /** 祖先 id 链（分号包裹、含自身，如 ;1;5;） */
  idPath?: string;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 分类下绑定的属性（needAttrs=true 时装配） */
  attrs?: MaterialCategoryAttrInput[];
}

/** 物料分类树节点 */
export interface MaterialCategoryTreeNode extends MaterialCategoryDTO {
  children?: MaterialCategoryTreeNode[];
}

/** 物料分类查询参数 */
export interface MaterialCategoryQuery {
  /** 主键 ID（精确匹配） */
  id?: number;
  /** ID 集合 */
  ids?: number[];
  /** 分类编码（精确匹配） */
  code?: string;
  /** 分类名称（模糊匹配） */
  nameLike?: string;
  /** 上级分类 ID（精确匹配） */
  parentId?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 是否装配分类下绑定的属性 */
  needAttrs?: boolean;
  /** 返回条数上限（列表/树接口，缺省 200 / 10000） */
  limitSize?: number;
}

/** 物料分类分页查询参数 */
export interface MaterialCategoryPageQuery
  extends MaterialCategoryQuery,
    PageParams {
  /** 排序，形如 ['id__DESC'] */
  sort?: string[];
}

/** 物料分类树查询参数（direction 传值时 rootId 必填） */
export interface MaterialCategoryTreeQuery extends MaterialCategoryQuery {
  /** 根节点 ID（取祖先链 / 子树时必填；不传返回全量森林） */
  rootId?: number;
  /** 方向：ASCENDANT 祖先链 / DESCENDANTS 子孙 */
  direction?: 'ASCENDANT' | 'DESCENDANTS';
}

/** 物料分类新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MaterialCategoryUpsertParams extends BaseUpsertParams {
  /** 分类编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 分类名称（必填） */
  name: string;
  /** 上级分类 ID（仅新增可传，创建后不可修改） */
  parentId?: number;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 分类下绑定的属性：传空数组即清空绑定，不传则不修改 */
  attrs?: MaterialCategoryAttrInput[];
}

/** 物料分类字典（web-options） */
async function materialCategoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询物料分类 */
export async function getMaterialCategoryPageApi(
  params: MaterialCategoryPageQuery,
) {
  return requestClient.post<PageResult<MaterialCategoryDTO>>(
    '/mdm/material-category/page',
    params,
  );
}

/** 物料分类列表（下拉候选） */
export async function getMaterialCategoryListApi(
  params?: MaterialCategoryQuery,
) {
  return requestClient.post<MaterialCategoryDTO[]>(
    '/mdm/material-category/list',
    params ?? {},
  );
}

/** 物料分类树（不传 direction 返回全量森林） */
export async function getMaterialCategoryTreeApi(
  params?: MaterialCategoryTreeQuery,
) {
  return requestClient.post<MaterialCategoryTreeNode[]>(
    '/mdm/material-category/tree',
    params ?? {},
  );
}

/** 物料分类详情（needAttrs 未显式声明时后端默认装配绑定属性） */
export async function getMaterialCategoryDetailApi(
  id: number,
  params?: MaterialCategoryQuery,
) {
  return requestClient.post<MaterialCategoryDTO>(
    '/mdm/material-category/detail',
    { id, ...params },
  );
}

/** 新增/修改物料分类（幂等 upsert） */
export async function upsertMaterialCategoryApi(
  params: MaterialCategoryUpsertParams,
) {
  return requestClient.post<{ category: MaterialCategoryDTO }>(
    '/mdm/material-category/upsert',
    params,
  );
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMaterialCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialCategoryWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
