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
 * 服务配置（Config）模块接口
 * @description 对接 infra-server /config/**、/config-value/**（基础设施域，代理前缀 /api/infra）：
 * 本文件聚合两个子域——服务配置（config）/ 配置项（config-value）：
 * - 服务配置：仅面向<b>后端系统参数</b>，一个后端服务一份配置集合（servername = 后端服务名），
 *   具体条目见 config-value 模块。业务服务通过 get-if-changed 按自身 servername 拉取配置，
 *   因此 servername 全局唯一；配置全局共享、不区分租户
 * - 配置项：挂在某个服务配置下（configId），同一配置下 code 唯一；树形配置通过 parentId
 *   自关联（顶级为 0），列表配置取值全部为顶级
 * - 与 dict 的关系：dict 为纯业务字典（code/name/type/status），不含归属；
 *   带归属（servername）的服务级配置在本模块维护
 * @note 后端请求体字段名为 servername（全小写，非驼峰），前端保持一致
 */

/* ============================ 服务配置（config） ============================ */

/**
 * 服务配置（Config）模块接口
 * @description 对接 infra-server /config/**（基础设施域，代理前缀 /api/infra）：
 * - 服务配置：仅面向<b>后端系统参数</b>，一个后端服务一份配置集合（servername = 后端服务名），
 *   具体条目见 config-value 模块。业务服务通过 get-if-changed 按自身 servername 拉取配置，
 *   因此 servername 全局唯一；配置全局共享、不区分租户
 * - 字段：servername 后端服务名（全局唯一，从注册中心服务列表选择）、
 *   type 结构类型（TREE 树形 / LIST 列表，决定配置项是否按父级组织）、
 *   status 启用状态、remark 备注、watermark 变更水位（其下配置项每次 upsert +1）
 * - 接口：POST /config/web-options 下拉字典（{ status, types }）、
 *   /config/page 分页、/config/list、/config/detail 详情（传 { id }）、
 *   /config/upsert 新增/修改、/config/owner/list 后端服务名列表
 *   （返回注册中心全部服务名）；
 *   无删除入口；查询/保存不传审计字段，操作人由后端从登录上下文注入
 * - 与 dict 的关系：dict 为纯业务字典（code/name/type/status），不含归属；
 *   带归属（servername）的服务级配置在本模块维护
 * @note 后端请求体字段名为 servername（全小写，非驼峰），前端保持一致
 */

/** 配置结构类型（与后端 Config.Type 对应） */
export type ConfigType = 'LIST' | 'TREE';

/** 配置启用状态（对应后端 EnableEnum） */
export type ConfigStatus = EnableStatus;

/** 服务配置实体/DTO */
export interface ConfigDTO extends BaseDTO {
  /** 后端服务名（全局唯一，业务服务按自身 servername 拉取配置） */
  servername?: string;
  /** 结构类型（TREE 树形 / LIST 列表） */
  type?: ConfigType;
  /** 启用状态（ENABLE / DISABLE） */
  status?: ConfigStatus;
  /** 备注 */
  remark?: string;
  /** 变更水位（后端维护，每次其下配置项变更 +1） */
  watermark?: number;
}

/** 服务配置分页查询条件 */
export interface ConfigPageQuery extends PageParams {
  /** 服务名（精确匹配） */
  servername?: string;
  /** 服务名（模糊匹配，servernameLike） */
  servernameLike?: string;
  /** 结构类型（精确匹配） */
  type?: ConfigType;
  /** 启用状态（精确匹配） */
  status?: ConfigStatus;
}

/** 服务配置新增/修改参数（业务字段 + 可选 id） */
export interface ConfigUpsertParams {
  /** 主键 ID：修改时必传，新增不传 */
  id?: number;
  /** 后端服务名（全局唯一，创建后不可修改） */
  servername: string;
  /** 结构类型（TREE / LIST） */
  type: ConfigType;
  /** 启用状态（ENABLE / DISABLE） */
  status: ConfigStatus;
  /** 备注 */
  remark?: string;
}

/** 结构类型内置选项（label 与后端 Config.Type 语义一致） */
export const CONFIG_TYPE_OPTIONS: WebOption[] = [
  { code: 'LIST', name: '列表' },
  { code: 'TREE', name: '树形' },
];

/** web-options 缓存路径 */
const CONFIG_OPTIONS_PATH = '/infra/config/web-options';

/**
 * 服务配置内置字典（web-options）
 * @description POST /config/web-options，返回分组选项
 * （status 启用状态、types 结构类型）
 */
async function configWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(CONFIG_OPTIONS_PATH, {});
}

/** 配置启用状态下拉选项（启用/禁用） */
export function getConfigStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(CONFIG_OPTIONS_PATH, configWebOptionsApi)
    .then((groups) => (groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 配置结构类型下拉选项（列表/树形） */
export function getConfigTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(CONFIG_OPTIONS_PATH, configWebOptionsApi)
    .then((groups) => (groups.types?.length ? groups.types : CONFIG_TYPE_OPTIONS))
    .catch(() => CONFIG_TYPE_OPTIONS);
}

/** 服务配置分页查询（POST /config/page） */
export async function getConfigPageApi(params: ConfigPageQuery) {
  return requestClient.post<PageResult<ConfigDTO>>('/infra/config/page', params);
}

/** 服务配置列表查询（POST /config/list） */
export async function getConfigListApi(params: ConfigPageQuery) {
  return requestClient.post<ConfigDTO[]>('/infra/config/list', params);
}

/** 服务配置详情（POST /config/detail） */
export async function getConfigDetailApi(id: number) {
  return requestClient.post<ConfigDTO>('/infra/config/detail', { id });
}

/** 服务配置新增/修改（POST /config/upsert，幂等） */
export async function upsertConfigApi(params: ConfigUpsertParams) {
  return requestClient.post<ConfigDTO>('/infra/config/upsert', params);
}

/**
 * 后端服务名选项（POST /config/owner/list）
 * @description 返回注册中心全部后端服务名（WebOption，code = name = 服务名），
 *   作为 config.servername 的可选值
 */
export async function getConfigOwnerOptionsApi(): Promise<WebOption[]> {
  return requestClient.post<WebOption[]>('/infra/config/owner/list', {});
}

/* ============================ 服务配置项（config-value） ============================ */

/**
 * 服务配置项（ConfigValue）模块接口
 * @description 对接 infra-server /config-value/**（基础设施域，代理前缀 /api/infra，
 * 本文件请求路径以 /infra 开头）：
 * - 配置项挂在某个服务配置下（configId），同一配置下 code 唯一；树形配置通过 parentId
 *   自关联（顶级为 0），列表配置取值全部为顶级
 * - 查询：POST /config-value/list（body 支持 rootOnly=true 时仅返回顶级取值）、
 *   POST /config-value/tree（body 支持 rootId：根节点的父 id，返回以 rootId 为父的整棵子树，
 *   不传 rootId 默认从顶级构建整树）、POST /config-value/page、POST /config-value/detail（传 { id }）
 * - 保存：POST /config-value/upsert 新增/修改（不传审计字段，操作人由后端从登录上下文注入）
 * - 后端暂无删除入口
 */

/** 配置项启用状态（对应后端 EnableEnum，与 ConfigValue.status 对齐） */
export type ConfigValueStatus = EnableStatus;

/** 配置项内容类型（对应后端 ConfigValue.ValueType） */
export type ConfigValueType = 'JSON_ARRAY' | 'JSON_OBJECT' | 'TEXT';

/** 配置项内容类型内置选项（desc 与后端 ValueType 一致，web-options 不可用时兜底） */
export const CONFIG_VALUE_TYPE_OPTIONS: WebOption[] = [
  { code: 'TEXT', name: '文本' },
  { code: 'JSON_OBJECT', name: 'JSON' },
  { code: 'JSON_ARRAY', name: '数组' },
];

/** 服务配置项实体/DTO */
export interface ConfigValueDTO extends BaseDTO {
  /** 父级配置项 id（树形配置用，顶级为 0） */
  parentId?: number;
  /** 所属配置 id（config.id） */
  configId?: number;
  /** 配置项编码（同一配置下唯一，业务侧按 code 取配置） */
  code?: string;
  /** 配置内容（文本或 JSON 字符串，解析方式由 valueType 决定） */
  value?: string;
  /** 配置内容类型（TEXT / JSON_OBJECT / JSON_ARRAY） */
  valueType?: ConfigValueType;
  /** 优先级（数值越小越靠前） */
  priority?: number;
  /** 启用状态（ENABLE / DISABLE） */
  status?: ConfigValueStatus;
  /** 备注 */
  remark?: string;
}

/** 服务配置项树节点（tree 接口返回，children 递归嵌套） */
export interface ConfigValueTreeNodeDTO extends ConfigValueDTO {
  /** 子节点 */
  children?: ConfigValueTreeNodeDTO[];
}

/** 服务配置项列表查询条件（POST /config-value/list） */
export interface ConfigValueListQuery {
  /** 所属配置 id（必传，避免混查其他配置） */
  configId: number;
  /** 仅返回顶级取值（parentId 为空），用于树形配置先加载根节点 */
  rootOnly?: boolean;
  /** 配置项编码（精确匹配） */
  code?: string;
  /** 启用状态（精确匹配） */
  status?: ConfigValueStatus;
}

/** 服务配置项树查询（POST /config-value/tree） */
export interface ConfigValueTreeQuery {
  /** 所属配置 id（必传，避免跨配置混树） */
  configId: number;
  /** 子树根节点的父 id：不传默认从顶级（parentId=0）开始构建整树 */
  rootId?: number;
}

/** 服务配置项新增/修改参数（业务字段 + 可选 id） */
export interface ConfigValueUpsertParams {
  /** 主键 ID：修改时必传，新增不传 */
  id?: number;
  /** 父级配置项 id（树形配置用；新增顶级可不传，后端默认 0） */
  parentId?: number;
  /** 所属配置 id（必传，创建后不可修改） */
  configId: number;
  /** 配置项编码（同一配置下唯一） */
  code: string;
  /** 配置内容（文本或 JSON 字符串） */
  value?: string;
  /** 配置内容类型（默认 TEXT） */
  valueType?: ConfigValueType;
  /** 优先级（默认 100，越小越靠前） */
  priority?: number;
  /** 启用状态（默认 ENABLE） */
  status?: ConfigValueStatus;
  /** 备注 */
  remark?: string;
}

/** web-options 缓存路径 */
const CONFIG_VALUE_OPTIONS_PATH = '/infra/config-value/web-options';

/**
 * 服务配置项内置字典（web-options）
 * @description POST /config-value/web-options，返回分组选项（status 启用状态、valueTypes 内容类型）
 */
async function configValueWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(CONFIG_VALUE_OPTIONS_PATH, {});
}

/** 配置项启用状态下拉选项（启用/禁用） */
export function getConfigValueStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(CONFIG_VALUE_OPTIONS_PATH, configValueWebOptionsApi)
    .then((groups) => (groups.status?.length ? groups.status : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 配置项内容类型下拉选项（文本/JSON/数组） */
export function getConfigValueTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(CONFIG_VALUE_OPTIONS_PATH, configValueWebOptionsApi)
    .then((groups) =>
      groups.valueTypes?.length ? groups.valueTypes : CONFIG_VALUE_TYPE_OPTIONS,
    )
    .catch(() => CONFIG_VALUE_TYPE_OPTIONS);
}

/** 服务配置项列表查询（POST /config-value/list；rootOnly=true 仅查顶级） */
export async function getConfigValueListApi(params: ConfigValueListQuery) {
  return requestClient.post<ConfigValueDTO[]>('/infra/config-value/list', params);
}

/** 服务配置项树查询（POST /config-value/tree；rootId 指定子树父节点） */
export async function getConfigValueTreeApi(params: ConfigValueTreeQuery) {
  return requestClient.post<ConfigValueTreeNodeDTO[]>(
    '/infra/config-value/tree',
    params,
  );
}

/** 服务配置项详情（POST /config-value/detail） */
export async function getConfigValueDetailApi(id: number) {
  return requestClient.post<ConfigValueDTO>('/infra/config-value/detail', { id });
}

/** 服务配置项新增/修改（POST /config-value/upsert，幂等） */
export async function upsertConfigValueApi(params: ConfigValueUpsertParams) {
  return requestClient.post<ConfigValueDTO>('/infra/config-value/upsert', params);
}
