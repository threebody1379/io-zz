// MDM 通用扩展属性（md_attr）模块接口
// 对接 mdm-server /attr/**（网关前缀 /mdm）；仅物料属性，type 固定为 MATERIAL
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入
// 属性全局可用，不绑定分类；type 为属性域，valueType 为录入方式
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

const OPTIONS_PATH = '/mdm/attr/web-options';
const BASE_PATH = '/mdm/attr';

/** 属性域：当前仅物料属性 */
export type AttrType = 'MATERIAL';
/** 录入方式 */
export type AttrValueType = 'DATE' | 'INPUT' | 'MULTI_SELECT' | 'NUMBER' | 'SELECT';

export const ATTR_TYPE_OPTIONS: WebOption[] = [
  { code: 'MATERIAL', name: '物料属性' },
];

export const ATTR_VALUE_TYPE_OPTIONS: WebOption[] = [
  { code: 'INPUT', name: '文本' },
  { code: 'SELECT', name: '单选' },
  { code: 'MULTI_SELECT', name: '多选' },
  { code: 'NUMBER', name: '数值' },
  { code: 'DATE', name: '日期' },
];

export interface AttrOption {
  value: string;
  label?: string;
}

export interface AttrDTO extends BaseDTO {
  code?: string;
  name: string;
  type?: AttrType;
  /** 录入方式 */
  valueType?: AttrValueType;
  options?: AttrOption[];
  isRequired?: boolean;
  priority?: number;
  status?: EnableStatus;
}

export interface AttrQuery {
  type?: AttrType;
  id?: number;
  ids?: number[];
  code?: string;
  nameLike?: string;
  valueType?: AttrValueType;
  status?: EnableStatus;
  limitSize?: number;
}

export interface AttrPageQuery extends AttrQuery, PageParams {
  sort?: string[];
}

export interface AttrUpsertParams extends BaseUpsertParams {
  type: AttrType;
  code?: string;
  name: string;
  valueType: AttrValueType;
  options?: AttrOption[];
  isRequired?: boolean;
  priority?: number;
  status?: EnableStatus;
}

async function attrWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

export async function getAttrPageApi(params: AttrPageQuery) {
  return requestClient.post<PageResult<AttrDTO>>(`${BASE_PATH}/page`, params);
}

export async function getAttrListApi(params?: AttrQuery) {
  return requestClient.post<AttrDTO[]>(`${BASE_PATH}/list`, params ?? {});
}

export async function getAttrDetailApi(id: number, params?: AttrQuery) {
  return requestClient.post<AttrDTO>(`${BASE_PATH}/detail`, { id, ...params });
}

export async function upsertAttrApi(params: AttrUpsertParams) {
  return requestClient.post<{ attr: AttrDTO }>(`${BASE_PATH}/upsert`, params);
}

export function getAttrTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, attrWebOptionsApi)
    .then((groups) => groups.types?.length ? groups.types : ATTR_TYPE_OPTIONS)
    .catch(() => ATTR_TYPE_OPTIONS);
}

export function getAttrValueTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, attrWebOptionsApi)
    .then((groups) => groups.valueTypes?.length ? groups.valueTypes : ATTR_VALUE_TYPE_OPTIONS)
    .catch(() => ATTR_VALUE_TYPE_OPTIONS);
}

export function getAttrStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, attrWebOptionsApi)
    .then((groups) => groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS)
    .catch(() => ENABLE_STATUS_OPTIONS);
}

// 旧名称兼容层：物料侧页面保持原调用名与「type = 录入方式」口径，底层统一走 /attr
export type MaterialAttrType = AttrValueType;
export type MaterialAttrOption = AttrOption;
export type MaterialAttrDTO = Omit<AttrDTO, 'type' | 'valueType'> & {
  /** 兼容旧字段：录入方式 */
  type?: AttrValueType;
  valueType?: AttrValueType;
  /** 属性域 */
  domainType?: AttrType;
};
export type MaterialAttrQuery = Omit<AttrQuery, 'type'> & { type?: AttrValueType };
export type MaterialAttrPageQuery = Omit<AttrPageQuery, 'type'> & { type?: AttrValueType };
export type MaterialAttrUpsertParams = BaseUpsertParams & {
  id?: number;
  code?: string;
  name: string;
  /** 兼容旧字段：录入方式 */
  type?: AttrValueType;
  options?: AttrOption[];
  isRequired?: boolean;
  priority?: number;
  status?: EnableStatus;
};

export const MATERIAL_ATTR_TYPE_OPTIONS = ATTR_VALUE_TYPE_OPTIONS;

function toMaterialAttr(attr: AttrDTO): MaterialAttrDTO {
  return { ...attr, type: attr.valueType, domainType: attr.type };
}

export async function getMaterialAttrPageApi(params?: MaterialAttrPageQuery) {
  const { type, ...rest } = params ?? {};
  const page = await getAttrPageApi({ ...rest, type: 'MATERIAL', valueType: type });
  return { ...page, records: (page.records ?? []).map(toMaterialAttr) };
}
export async function getMaterialAttrListApi(params?: MaterialAttrQuery) {
  const { type, ...rest } = params ?? {};
  const list = await getAttrListApi({ ...rest, type: 'MATERIAL', valueType: type });
  return list.map(toMaterialAttr);
}
export async function getMaterialAttrDetailApi(id: number, params?: MaterialAttrQuery) {
  const { type, ...rest } = params ?? {};
  const detail = await getAttrDetailApi(id, { ...rest, type: 'MATERIAL', valueType: type });
  return toMaterialAttr(detail);
}
export async function upsertMaterialAttrApi(params: MaterialAttrUpsertParams) {
  const { type, ...rest } = params;
  return upsertAttrApi({ ...rest, type: 'MATERIAL', valueType: type ?? 'INPUT' });
}
export const getMaterialAttrTypeOptions = getAttrValueTypeOptions;
export const getMaterialAttrStatusOptions = getAttrStatusOptions;
