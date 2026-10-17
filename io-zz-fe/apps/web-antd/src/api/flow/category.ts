import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/**
 * 流程分类（TemplateCategory）模块接口
 * @description 对接 flow-server /template-category/**：
 * - 分类为租户内树形基础数据：parentId 指向上级分类（根节点不传/为空），idPath 为祖先 id 链
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - code 精确匹配、name 模糊匹配、status 为 EnableEnum（ENABLE/DISABLE）
 * - /tree 一次性返回全量树（children 递归嵌套，按 priority 排序）
 * - upsert 幂等：带 id 更新，不带 id 新增；编辑时可变更上级分类，后端负责防环与子树路径刷新
 * - 新增/编辑不传任何审计字段（创建人/时间、修改人/时间等），由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const CATEGORY_OPTIONS_PATH = '/flow/template-category/web-options';

/** 分类状态（对应后端 EnableEnum） */
export type CategoryStatus = 'DISABLE' | 'ENABLE';

/** 分类实体 */
export interface CategoryDTO extends BaseDTO {
  /** 分类编码（租户内唯一，新增可留空由后端生成） */
  code?: string;
  /** 分类名称 */
  name: string;
  /** 上级分类ID，null/undefined 表示顶级分类 */
  parentId?: null | number;
  /** 祖先进路 id 链（分号分隔，不含自身，根节点为空串） */
  idPath?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: CategoryStatus;
  /** 子分类列表（tree 接口返回时递归填充） */
  children?: CategoryDTO[];
}

/** 分类树节点（POST /template-category/tree 返回，children 递归嵌套） */
export type CategoryTreeNode = CategoryDTO;

/** 分类查询参数（后端 ListReq） */
export interface CategoryQuery {
  /** 分类 ID */
  id?: number;
  /** 分类编码（精确匹配） */
  code?: string;
  /** 分类名称（模糊匹配） */
  name?: string;
  /** 上级分类ID（精确匹配，查直属下级） */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: CategoryStatus;
  /** 树查询根节点父ID：不传由后端自动识别全部根节点 */
  rootId?: number;
  /** 查询行数上限（树查询后端默认 10000） */
  limitSize?: number;
}

/** 分类分页查询参数 */
export interface CategoryPageQuery extends PageParams {
  /** 分类编码（精确匹配） */
  code?: string;
  /** 分类名称（模糊匹配） */
  name?: string;
  /** 上级分类ID（精确匹配） */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: CategoryStatus;
}

/**
 * 分类新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * parentId 传 null 或不下发均表示顶级分类。
 */
export interface CategoryUpsertParams extends BaseUpsertParams {
  /** 分类编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 分类名称（必填） */
  name: string;
  /** 上级分类ID（不传表示顶级分类） */
  parentId?: number;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: CategoryStatus;
}

/**
 * 分类字典（web-options）
 * @description POST /template-category/web-options，返回 { statuses }
 */
async function categoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(CATEGORY_OPTIONS_PATH);
}

/**
 * 分页查询分类
 * @description POST /template-category/page
 */
export async function getCategoryPageApi(params: CategoryPageQuery) {
  return requestClient.post<PageResult<CategoryDTO>>(
    '/flow/template-category/page',
    params,
  );
}

/**
 * 分类列表
 * @description POST /template-category/list
 */
export async function getCategoryListApi(params?: CategoryQuery) {
  return requestClient.post<CategoryDTO[]>('/flow/template-category/list', params ?? {});
}

/**
 * 分类树
 * @description POST /template-category/tree：一次性返回全量树，children 递归嵌套
 */
export async function getCategoryTreeApi(params?: CategoryQuery) {
  return requestClient.post<CategoryTreeNode[]>(
    '/flow/template-category/tree',
    params ?? {},
  );
}

/**
 * 分类详情
 * @description POST /template-category/detail
 */
export async function getCategoryDetailApi(id: number) {
  return requestClient.post<CategoryDTO>('/flow/template-category/detail', { id });
}

/**
 * 新增/修改分类（幂等 upsert）
 * @description POST /template-category/upsert：带 id 更新，不带 id 新增；
 * 请求体仅含业务字段，审计字段由后端注入
 */
export async function upsertCategoryApi(params: CategoryUpsertParams) {
  return requestClient.post<{ category: CategoryDTO }>(
    '/flow/template-category/upsert',
    params,
  );
}

/**
 * 分类状态下拉选项
 * @description 优先取 /template-category/web-options（已缓存），不可用则用内置兜底字典
 */
export function getCategoryStatusOptions(): Promise<WebOption[]> {
  const CATEGORY_STATUS_OPTIONS: WebOption[] = [
    { code: 'ENABLE', name: '启用' },
    { code: 'DISABLE', name: '禁用' },
  ];
  return cachedWebOptions(CATEGORY_OPTIONS_PATH, categoryWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : CATEGORY_STATUS_OPTIONS,
    )
    .catch(() => CATEGORY_STATUS_OPTIONS);
}
