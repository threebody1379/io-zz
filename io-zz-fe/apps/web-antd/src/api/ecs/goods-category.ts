// 商品分类（goods_category）模块接口
// 对接 ecs-server /ecs/goods/category/**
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
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

import type { GoodsAttachmentDTO, GoodsAttachmentInput } from './goods-attachment';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/goods/category/web-options';

/**
 * 分类上的属性取值（来自 goods_attr_ref，仅展示/回填用）
 * @description attrValue 为实际取值（SELECT/MULTI_SELECT 存选项 code；INPUT 存手工文本）
 */
export interface GoodsCategoryAttrValueDTO {
  /** 属性ID（goods_attr.id） */
  attrId?: number;
  /** 属性编码（冗余） */
  attrCode?: string;
  /** 属性名称（冗余） */
  attrName?: string;
  /** 属性值 */
  attrValue?: string;
}

/**
 * 商品分类实体
 * @description 树形基础数据：parentId 指向上级分类（根节点不传/为空），
 * idPath 为祖先 id 链（分号包裹、含自身，如 ;1;5;），由后端维护，前端只读
 */
export interface GoodsCategoryDTO extends BaseDTO {
  /** 分类编码（唯一，新增可留空由后端生成） */
  code?: string;
  /** 分类名称 */
  name: string;
  /** 分类图标URL */
  icon?: string;
  /** 上级分类ID，null/undefined 表示顶级分类 */
  parentId?: null | number;
  /** 祖先id链（分号包裹、含自身，如 ;1;5;），后端维护 */
  idPath?: string;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 子分类列表（tree 接口返回时递归填充） */
  children?: GoodsCategoryDTO[];
  /** 属性取值（来自 goods_attr_ref，仅展示/回填用；needAttrs=true 时回填） */
  attrs?: GoodsCategoryAttrValueDTO[];
  /** 附件（来自 goods_attachment，仅展示用） */
  attachments?: GoodsAttachmentDTO[];
}

/** 分类树节点（POST /goods/category/tree 返回，children 递归嵌套） */
export type GoodsCategoryTreeNode = GoodsCategoryDTO;

/** 分类查询参数（后端 ListReq） */
export interface GoodsCategoryQuery {
  /** 分类 ID */
  id?: number;
  /** 分类编码（精确匹配） */
  code?: string;
  /** 分类名称（模糊匹配） */
  name?: string;
  /** 上级分类ID（精确匹配，查直属下级） */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 树查询根节点父ID：不传由后端自动识别全部根节点 */
  rootId?: number;
  /** 树查询方向：DESCENDANTS 子孙 / ASCENDANT 祖先（指定时 rootId 必填） */
  direction?: 'ASCENDANT' | 'DESCENDANTS';
  /** 是否返回属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
  /** 查询行数上限（树查询后端默认 10000） */
  limitSize?: number;
}

/** 分类分页查询参数 */
export interface GoodsCategoryPageQuery extends PageParams {
  /** 分类编码（精确匹配） */
  code?: string;
  /** 分类名称（模糊匹配） */
  name?: string;
  /** 上级分类ID（精确匹配） */
  parentId?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 是否返回属性取值（goods_attr_ref） */
  needAttrs?: boolean;
  /** 是否返回附件（goods_attachment） */
  needAttachments?: boolean;
}

/**
 * 分类新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * parentId 不传表示顶级分类；上级分类创建后不可修改（编辑时需与创建值一致）。
 */
export interface GoodsCategoryUpsertParams extends BaseUpsertParams {
  /** 分类编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 分类名称（必填） */
  name: string;
  /** 分类图标URL */
  icon?: string;
  /** 上级分类ID（不传表示顶级分类） */
  parentId?: number;
  /** 显示顺序（升序，数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 属性取值（分类维度，存于 goods_attr_ref；不传表示不修改，传空数组表示清空） */
  attrs?: {
    /** 属性ID（goods_attr.id） */
    attrId: number;
    /** 属性编码 */
    attrCode?: string;
    /** 属性名称 */
    attrName?: string;
    /** 属性值 */
    attrValue?: string;
  }[];
  /** 附件（直接归属该分类，存于 goods_attachment；后端按所属对象设置 refType/refId） */
  attachments?: GoodsAttachmentInput[];
}

/** 分类字典（web-options） */
async function goodsCategoryWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询分类 */
export async function getGoodsCategoryPageApi(params: GoodsCategoryPageQuery) {
  return requestClient.post<PageResult<GoodsCategoryDTO>>(
    '/ecs/goods/category/page',
    params,
  );
}

/** 分类列表 */
export async function getGoodsCategoryListApi(params?: GoodsCategoryQuery) {
  return requestClient.post<GoodsCategoryDTO[]>('/ecs/goods/category/list', params ?? {});
}

/**
 * 分类树
 * @description POST /ecs/goods/category/tree：一次性返回全量树，children 递归嵌套，按 priority 排序
 */
export async function getGoodsCategoryTreeApi(params?: GoodsCategoryQuery) {
  return requestClient.post<GoodsCategoryTreeNode[]>(
    '/ecs/goods/category/tree',
    params ?? {},
  );
}

/** 分类详情（needAttrs=true 时回填属性取值，needAttachments=true 时回填附件） */
export async function getGoodsCategoryDetailApi(id: number) {
  return requestClient.post<GoodsCategoryDTO>('/ecs/goods/category/detail', {
    id,
    needAttrs: true,
    needAttachments: true,
  });
}

/** 新增/修改分类（幂等 upsert） */
export async function upsertGoodsCategoryApi(params: GoodsCategoryUpsertParams) {
  return requestClient.post<{ category: GoodsCategoryDTO }>(
    '/ecs/goods/category/upsert',
    params,
  );
}

/** 分类状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getGoodsCategoryStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, goodsCategoryWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
