// 物料扩展属性（md_material_attr）模块接口
// 对接 mdm-server /material-attr/**（网关前缀 /mdm，服务内路径 /material-attr/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：属性不存分类 ID，适用范围由「分类-属性绑定」表达——
// 未被任何分类绑定 = 全局可用；绑定后只在该分类及子树生效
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
const OPTIONS_PATH = '/mdm/material-attr/web-options';

/** 属性录入方式（对应后端 MaterialAttr.AttrTypeEnum） */
export type MaterialAttrType =
  | 'DATE'
  | 'INPUT'
  | 'MULTI_SELECT'
  | 'NUMBER'
  | 'SELECT';

/** 录入方式内置兜底字典（与后端 AttrTypeEnum 中文 desc 对齐） */
export const MATERIAL_ATTR_TYPE_OPTIONS: WebOption[] = [
  { code: 'INPUT', name: '文本' },
  { code: 'SELECT', name: '单选' },
  { code: 'MULTI_SELECT', name: '多选' },
  { code: 'NUMBER', name: '数值' },
  { code: 'DATE', name: '日期' },
];

/** 属性候选项（SELECT / MULTI_SELECT 使用） */
export interface MaterialAttrOption {
  /** 选项值（存储值） */
  value: string;
  /** 选项名称（展示名） */
  label?: string;
}

/** 物料扩展属性实体 */
export interface MaterialAttrDTO extends BaseDTO {
  /** 属性编码（租户内唯一，创建后不可变，新增可留空由发号器生成） */
  code?: string;
  /** 属性名称 */
  name: string;
  /** 录入方式（INPUT/SELECT/MULTI_SELECT/NUMBER/DATE） */
  type?: MaterialAttrType;
  /** 候选项：仅 SELECT / MULTI_SELECT 使用 */
  options?: MaterialAttrOption[];
  /** 是否必填（默认 false） */
  isRequired?: boolean;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 物料扩展属性查询参数 */
export interface MaterialAttrQuery {
  /** 主键 ID（精确匹配） */
  id?: number;
  /** ID 集合 */
  ids?: number[];
  /** 属性编码（精确匹配） */
  code?: string;
  /** 属性名称（模糊匹配） */
  nameLike?: string;
  /** 录入方式 */
  type?: MaterialAttrType;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限（列表接口，缺省 200） */
  limitSize?: number;
}

/** 物料扩展属性分页查询参数 */
export interface MaterialAttrPageQuery extends MaterialAttrQuery, PageParams {
  /** 排序，形如 ['id__DESC'] */
  sort?: string[];
}

/** 物料扩展属性新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface MaterialAttrUpsertParams extends BaseUpsertParams {
  /** 属性编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 属性名称（必填） */
  name: string;
  /** 录入方式（必填） */
  type: MaterialAttrType;
  /** 候选项：仅 SELECT / MULTI_SELECT 可传，非选项型传空数组 */
  options?: MaterialAttrOption[];
  /** 是否必填 */
  isRequired?: boolean;
  /** 显示顺序（数字越小越靠前） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 需要显式置空的实体属性名（仅 options 允许） */
  updateNullFields?: string[];
}

/** 物料扩展属性字典（web-options） */
async function materialAttrWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询物料扩展属性 */
export async function getMaterialAttrPageApi(
  params: MaterialAttrPageQuery,
) {
  return requestClient.post<PageResult<MaterialAttrDTO>>(
    '/mdm/material-attr/page',
    params,
  );
}

/** 物料扩展属性列表（物料表单的扩展属性候选） */
export async function getMaterialAttrListApi(params?: MaterialAttrQuery) {
  return requestClient.post<MaterialAttrDTO[]>(
    '/mdm/material-attr/list',
    params ?? {},
  );
}

/** 物料扩展属性详情 */
export async function getMaterialAttrDetailApi(id: number) {
  return requestClient.post<MaterialAttrDTO>('/mdm/material-attr/detail', {
    id,
  });
}

/** 新增/修改物料扩展属性（幂等 upsert） */
export async function upsertMaterialAttrApi(
  params: MaterialAttrUpsertParams,
) {
  return requestClient.post<{ attr: MaterialAttrDTO }>(
    '/mdm/material-attr/upsert',
    params,
  );
}

/** 录入方式下拉选项（web-options 缓存，含内置兜底） */
export function getMaterialAttrTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialAttrWebOptionsApi)
    .then((groups) =>
      groups.types?.length ? groups.types : MATERIAL_ATTR_TYPE_OPTIONS,
    )
    .catch(() => MATERIAL_ATTR_TYPE_OPTIONS);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getMaterialAttrStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, materialAttrWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
