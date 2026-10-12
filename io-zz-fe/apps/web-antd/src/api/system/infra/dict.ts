import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';
import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 数据字典（Dict）模块接口
 * @description 对接 infra-server /dict/**、/dict-value/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合两个子域——字典（dict）/ 字典取值（dict-value）：
 * - 字典维护：code 字典编码（唯一键，业务侧通过编码引用字典值）、name 字典名称、
 *   type 结构类型（TREE 树形 / LIST 列表，决定字典值是否按父级组织）、
 *   status 启用状态、remark 备注、watermark 取值变更水位（每次其下取值 upsert 时
 *   后端自增 +1，调用方可据此判断本地缓存是否需刷新）
 * - 字典值：挂在某个字典下（dictId），同一字典下 code 唯一；树形字典通过 parentId 自关联（顶级为 0）
 * - 归属规则：带 ownerType / servername 的服务级配置已拆分到 config 模块
 *   （见 system/infra/config.ts），dict 只保留纯字典字段，不再有归属类型
 * - 接口：POST /dict/web-options、/dict/page、/dict/list、/dict/detail、/dict/upsert；
 *   字典值接口：POST /dict-value/list、/dict-value/tree、/dict-value/page、
 *   /dict-value/detail、/dict-value/upsert；查询/保存不传审计字段，操作人由后端注入
 * @note OpenAPI 文档中 /dict/upsert、/dict/page、/dict-value/* 复用了通用 UpsertReq/PageReq
 *   （含 content/providers 等短信字段），属代码生成 schema 失真；
 *   真实业务字段以各自 DTO 为准
 */

/* ============================ 数据字典（dict） ============================ */

/** 字典结构类型（与后端 Dict.Type 对应） */
export type DictType = 'LIST' | 'TREE';

/** 字典启用状态（对应后端 EnableEnum） */
export type DictStatus = EnableStatus;

/** 字典实体/DTO */
export interface DictDTO extends BaseDTO {
  /** 字典编码（唯一键，业务侧引用字典值的入口） */
  code?: string;
  /** 字典名称（展示用） */
  name?: string;
  /** 结构类型（TREE 树形 / LIST 列表） */
  type?: DictType;
  /** 启用状态（ENABLE / DISABLE） */
  status?: DictStatus;
  /** 备注 */
  remark?: string;
  /** 取值变更水位（后端维护，每次其下字典取值变更 +1） */
  watermark?: number;
}

/** 字典分页查询条件 */
export interface DictPageQuery extends PageParams {
  /** 字典编码（精确匹配） */
  code?: string;
  /** 字典名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 结构类型（精确匹配） */
  type?: DictType;
  /** 启用状态（精确匹配） */
  status?: DictStatus;
}

/** 字典新增/修改参数（业务字段 + 可选 id） */
export interface DictUpsertParams {
  /** 主键 ID：修改时必传，新增不传 */
  id?: number;
  /** 字典编码（唯一，创建后不可修改） */
  code: string;
  /** 字典名称 */
  name: string;
  /** 结构类型（TREE / LIST） */
  type: DictType;
  /** 启用状态（ENABLE / DISABLE） */
  status: DictStatus;
  /** 备注 */
  remark?: string;
}

/** 结构类型内置选项（label 与后端 Dict.Type 语义一致） */
export const DICT_TYPE_OPTIONS: WebOption[] = [
  { code: 'LIST', name: '列表' },
  { code: 'TREE', name: '树形' },
];

/** web-options 缓存路径 */
const DICT_OPTIONS_PATH = '/infra/dict/web-options';

/**
 * 字典内置字典（web-options）
 * @description POST /dict/web-options，返回分组选项（status 启用状态、types 结构类型）
 */
async function dictWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(DICT_OPTIONS_PATH, {});
}

/** 字典分页查询（POST /dict/page） */
export async function getDictPageApi(params: DictPageQuery) {
  return requestClient.post<PageResult<DictDTO>>('/infra/dict/page', params);
}

/** 字典列表查询（POST /dict/list） */
export async function getDictListApi(params: DictPageQuery) {
  return requestClient.post<DictDTO[]>('/infra/dict/list', params);
}

/** 字典详情（POST /dict/detail） */
export async function getDictDetailApi(id: number) {
  return requestClient.post<DictDTO>('/infra/dict/detail', { id });
}

/** 字典新增/修改（POST /dict/upsert，幂等） */
export async function upsertDictApi(params: DictUpsertParams) {
  return requestClient.post<DictDTO>('/infra/dict/upsert', params);
}

/** 字典启用状态下拉选项（启用/禁用，后端 EnableEnum 内置字典） */
export function getDictStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(DICT_OPTIONS_PATH, dictWebOptionsApi)
    .then((groups) => (groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 字典结构类型下拉选项（列表/树形） */
export function getDictTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(DICT_OPTIONS_PATH, dictWebOptionsApi)
    .then((groups) => (groups.types?.length ? groups.types : DICT_TYPE_OPTIONS))
    .catch(() => DICT_TYPE_OPTIONS);
}

/* ============================ 字典取值（dict-value） ============================ */

/**
 * 数据字典取值（DictValue）模块接口
 * @description 对接 infra-server /dict-value/**（基础设施域，代理前缀 /api/infra，本文件请求路径以 /infra 开头）：
 * - 取值挂在某个字典下（dictId），同一字典下 code 唯一；树形字典通过 parentId 自关联（顶级为 0），
 *   列表字典取值全部为顶级
 * - 查询：POST /dict-value/list（body 支持 rootOnly=true 时仅返回顶级取值）、
 *   POST /dict-value/tree（body 支持 rootId：根节点的父 id，返回以 rootId 为父的整棵子树，
 *   不传 rootId 默认从顶级构建整树）、POST /dict-value/page、POST /dict-value/detail（传 { id }）
 * - 保存：POST /dict-value/upsert 新增/修改（不传审计字段，操作人由后端从登录上下文注入）
 * - 后端暂无删除入口（/dict-value/delete 未提供）
 * @note OpenAPI 文档中 /dict-value/upsert、/dict-value/page 复用了通用 UpsertReq/PageReq
 *   （含 content/providers 等短信字段），属代码生成 schema 失真；
 *   DictValue 真实业务字段以 DictValueDTO 为准（dictId / parentId / code / value /
 *   valueType / priority / remark / status）
 */

/** 取值启用状态（对应后端 EnableEnum，与 DictValueDTO.status 对齐） */
export type DictValueStatus = EnableStatus;

/** 取值内容类型（对应后端 DictValue.ValueType） */
export type DictValueValueType = 'JSON_ARRAY' | 'JSON_OBJECT' | 'TEXT';

/** 取值内容类型内置选项（desc 与后端 ValueType 一致，web-options 不可用时兜底） */
export const DICT_VALUE_TYPE_OPTIONS: WebOption[] = [
  { code: 'TEXT', name: '文本' },
  { code: 'JSON_OBJECT', name: 'JSON' },
  { code: 'JSON_ARRAY', name: '数组' },
];

/** 字典取值实体/DTO */
export interface DictValueDTO extends BaseDTO {
  /** 父级取值 id（树形字典用，顶级为 0） */
  parentId?: number;
  /** 所属字典 id（dict.id） */
  dictId?: number;
  /** 取值编码（同一字典下唯一，业务侧按 code 匹配） */
  code?: string;
  /** 取值内容（文本或 JSON 字符串，解析方式由 valueType 决定） */
  value?: string;
  /** 取值内容类型（TEXT / JSON_OBJECT / JSON_ARRAY） */
  valueType?: DictValueValueType;
  /** 优先级（数值越小越靠前） */
  priority?: number;
  /** 启用状态（ENABLE / DISABLE） */
  status?: DictValueStatus;
  /** 备注 */
  remark?: string;
}

/** 字典取值树节点（tree 接口返回，children 递归嵌套） */
export interface DictValueTreeNodeDTO extends DictValueDTO {
  /** 子节点 */
  children?: DictValueTreeNodeDTO[];
}

/** 字典取值列表查询条件（POST /dict-value/list） */
export interface DictValueListQuery {
  /** 所属字典 id（与 dictCode 二选一，避免混查其他字典） */
  dictId?: number;
  /** 所属字典编码（与 dictId 二选一；前端通用配置字典编码即应用编码） */
  dictCode?: string;
  /** 仅返回顶级取值（parentId 为空），用于树形字典先加载根节点 */
  rootOnly?: boolean;
  /** 取值编码（精确匹配） */
  code?: string;
  /** 启用状态（精确匹配） */
  status?: DictValueStatus;
}

/** 字典取值树查询（POST /dict-value/tree） */
export interface DictValueTreeQuery {
  /** 所属字典 id（必传，避免跨字典混树） */
  dictId: number;
  /** 子树根节点的父 id：不传默认从顶级（parentId=0）开始构建整树 */
  rootId?: number;
}

/** 字典取值新增/修改参数（业务字段 + 可选 id） */
export interface DictValueUpsertParams {
  /** 主键 ID：修改时必传，新增不传 */
  id?: number;
  /** 父级取值 id（树形字典用；新增顶级可不传，后端默认 0） */
  parentId?: number;
  /** 所属字典 id（必传，创建后不可修改） */
  dictId: number;
  /** 取值编码（同一字典下唯一） */
  code: string;
  /** 取值内容（文本或 JSON 字符串） */
  value?: string;
  /** 取值内容类型（默认 TEXT） */
  valueType?: DictValueValueType;
  /** 优先级（默认 100，越小越靠前） */
  priority?: number;
  /** 启用状态（默认 ENABLE） */
  status?: DictValueStatus;
  /** 备注 */
  remark?: string;
}

/** web-options 缓存路径 */
const DICT_VALUE_OPTIONS_PATH = '/infra/dict-value/web-options';

/**
 * 字典取值内置字典（web-options）
 * @description POST /dict-value/web-options，返回分组选项（status 启用状态、valueTypes 取值内容类型）
 */
async function dictValueWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(DICT_VALUE_OPTIONS_PATH, {});
}

/** 取值启用状态下拉选项（启用/禁用） */
export function getDictValueStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(DICT_VALUE_OPTIONS_PATH, dictValueWebOptionsApi)
    .then((groups) => groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS)
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 取值内容类型下拉选项（文本/JSON/数组） */
export function getDictValueTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(DICT_VALUE_OPTIONS_PATH, dictValueWebOptionsApi)
    .then((groups) =>
      groups.valueTypes?.length ? groups.valueTypes : DICT_VALUE_TYPE_OPTIONS,
    )
    .catch(() => DICT_VALUE_TYPE_OPTIONS);
}

/** 字典取值列表查询（POST /dict-value/list；rootOnly=true 仅查顶级） */
export async function getDictValueListApi(params: DictValueListQuery) {
  return requestClient.post<DictValueDTO[]>('/infra/dict-value/list', params);
}

/** 字典取值树查询（POST /dict-value/tree；rootId 指定子树父节点） */
export async function getDictValueTreeApi(params: DictValueTreeQuery) {
  return requestClient.post<DictValueTreeNodeDTO[]>('/infra/dict-value/tree', params);
}

/** 字典取值详情（POST /dict-value/detail） */
export async function getDictValueDetailApi(id: number) {
  return requestClient.post<DictValueDTO>('/infra/dict-value/detail', { id });
}

/** 字典取值新增/修改（POST /dict-value/upsert，幂等） */
export async function upsertDictValueApi(params: DictValueUpsertParams) {
  return requestClient.post<DictValueDTO>('/infra/dict-value/upsert', params);
}
