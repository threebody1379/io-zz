// 品牌主数据接口（物料域共用，对接 mdm-server /brand/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入。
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

const OPTIONS_PATH = '/mdm/brand/web-options';

/** 品牌主档（物料与 SKU 共用） */
export interface BrandDTO extends BaseDTO {
  /** 品牌编码（租户内唯一，创建后不可变） */
  code?: string;
  /** 品牌名称 */
  name: string;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 乐观锁版本号：更新必传 */
  version?: number;
}

export interface BrandQuery {
  id?: number;
  ids?: number[];
  code?: string;
  codeLike?: string;
  nameLike?: string;
  status?: EnableStatus;
  keyword?: string;
  limitSize?: number;
}

export interface BrandPageQuery extends BrandQuery, PageParams {
  sort?: string[];
}

export interface BrandUpsertParams extends BaseUpsertParams {
  /** 新增可留空由后端生成；编辑时不可修改 */
  code?: string;
  name: string;
  remark?: string;
  status?: EnableStatus;
  /** 乐观锁版本号：更新必传 */
  version?: number;
  /** 需要显式置空的实体属性名，目前仅 ['remark'] */
  updateNullFields?: string[];
}

async function brandWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

export async function getBrandPageApi(params: BrandPageQuery) {
  return requestClient.post<PageResult<BrandDTO>>('/mdm/brand/page', params);
}

export async function getBrandListApi(params?: BrandQuery) {
  return requestClient.post<BrandDTO[]>('/mdm/brand/list', params ?? {});
}

export async function getBrandDetailApi(id: number) {
  return requestClient.post<BrandDTO>('/mdm/brand/detail', { id });
}

export async function upsertBrandApi(params: BrandUpsertParams) {
  return requestClient.post<{ brand: BrandDTO }>('/mdm/brand/upsert', params);
}

export function getBrandStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, brandWebOptionsApi)
    .then((groups) => (groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
