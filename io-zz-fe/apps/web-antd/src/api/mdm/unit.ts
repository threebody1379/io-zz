// 计量单位（md_unit）模块接口
// 对接 mdm-server /unit/**（网关前缀 /mdm，服务内路径 /unit/**）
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

/** web-options 缓存路径 */
const OPTIONS_PATH = '/mdm/unit/web-options';

/** 量纲（对应后端 Unit.DimensionEnum）：限定可换算范围，物料基础单位与辅助单位量纲必须一致 */
export type UnitDimension = 'COUNT' | 'LENGTH' | 'VOLUME' | 'WEIGHT';

/** 量纲内置兜底字典（与后端 DimensionEnum 中文 desc 对齐） */
export const UNIT_DIMENSION_OPTIONS: WebOption[] = [
  { code: 'COUNT', name: '计数' },
  { code: 'WEIGHT', name: '重量' },
  { code: 'LENGTH', name: '长度' },
  { code: 'VOLUME', name: '体积' },
];

/** 计量单位实体 */
export interface UnitDTO extends BaseDTO {
  /** 单位编码（租户内唯一，创建后不可变，新增可留空由发号器生成） */
  code?: string;
  /** 单位名称 */
  name: string;
  /** 单位符号，如 kg / pcs */
  symbol?: string;
  /** 量纲（COUNT/LENGTH/VOLUME/WEIGHT） */
  dimension?: UnitDimension;
  /** 数量小数位（0~6，0 表示整数） */
  decimalPlaces?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 计量单位查询参数 */
export interface UnitQuery {
  /** 主键 ID（精确匹配） */
  id?: number;
  /** ID 集合 */
  ids?: number[];
  /** 单位编码（精确匹配） */
  code?: string;
  /** 单位名称（模糊匹配） */
  nameLike?: string;
  /** 量纲 */
  dimension?: UnitDimension;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限（列表接口，缺省 200） */
  limitSize?: number;
}

/** 计量单位分页查询参数 */
export interface UnitPageQuery extends PageParams, UnitQuery {
  /** 排序，形如 ['id__DESC']；缺省由后端按 id 倒序 */
  sort?: string[];
}

/** 计量单位新增/修改参数（仅业务字段 + 可选 id；审计字段不传） */
export interface UnitUpsertParams extends BaseUpsertParams {
  /** 单位编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 单位名称（必填） */
  name: string;
  /** 单位符号 */
  symbol?: string;
  /** 量纲（必填） */
  dimension: UnitDimension;
  /** 数量小数位（0~6） */
  decimalPlaces?: number;
  /** 状态 */
  status?: EnableStatus;
}

/** 计量单位字典（web-options） */
async function unitWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询计量单位 */
export async function getUnitPageApi(params: UnitPageQuery) {
  return requestClient.post<PageResult<UnitDTO>>('/mdm/unit/page', params);
}

/** 计量单位列表（下拉候选） */
export async function getUnitListApi(params?: UnitQuery) {
  return requestClient.post<UnitDTO[]>('/mdm/unit/list', params ?? {});
}

/** 计量单位详情 */
export async function getUnitDetailApi(id: number) {
  return requestClient.post<UnitDTO>('/mdm/unit/detail', { id });
}

/** 新增/修改计量单位（幂等 upsert） */
export async function upsertUnitApi(params: UnitUpsertParams) {
  return requestClient.post<{ unit: UnitDTO }>('/mdm/unit/upsert', params);
}

/** 量纲下拉选项（web-options 缓存，含内置兜底） */
export function getUnitDimensionOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, unitWebOptionsApi)
    .then((groups) =>
      groups.dimensions?.length ? groups.dimensions : UNIT_DIMENSION_OPTIONS,
    )
    .catch(() => UNIT_DIMENSION_OPTIONS);
}

/** 状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
export function getUnitStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, unitWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
