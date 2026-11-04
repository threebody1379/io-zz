// 门店档案（merchant_store）模块接口
// 对接 ecs-server /ecs/store/**（一商户多门店）
// 约定：POST + JSON body；upsert 幂等；门店编码即线下支付渠道门店号，创建后不可变；
// 归属商户（merchantId）创建后不可变；门店附件为全量覆盖（null 不改、空数组清空）
import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import type {
  MerchantAttachment,
  MerchantAttachmentInput,
} from './merchant';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../common';

/** web-options 缓存路径 */
const OPTIONS_PATH = '/ecs/store/web-options';

/** 门店能力（对应后端 MerchantStore.Feature 特性位） */
export type MerchantStoreFeature = 'DELIVERY' | 'SELF_PICKUP';

/** 门店实体（merchant_store） */
export interface MerchantStoreDTO extends BaseDTO {
  /** 归属商户ID（merchant.id，创建后不可变） */
  merchantId: number;
  /** 归属商户名称（needMerchant=true 时回查） */
  merchantName?: string;
  /** 门店编码（唯一，创建后不可变；线下支付渠道门店号） */
  code?: string;
  /** 门店名称 */
  name: string;
  /** 门头图 / Logo */
  logo?: string;
  /** 门店联系人 */
  contactName?: string;
  /** 门店联系电话 */
  phone?: string;
  /** 营业时间 */
  businessHours?: string;
  /** 省 */
  province?: string;
  /** 省编码（region.code） */
  provinceCode?: string;
  /** 市 */
  city?: string;
  /** 市编码（region.code） */
  cityCode?: string;
  /** 区 / 县 */
  district?: string;
  /** 区 / 县编码（region.code） */
  districtCode?: string;
  /** 镇 / 乡 / 街道 */
  town?: string;
  /** 镇编码（region.code） */
  townCode?: string;
  /** 详细地址 */
  detail?: string;
  /** 经度 */
  longitude?: number;
  /** 纬度 */
  latitude?: number;
  /** 高德 POI ID */
  poiId?: string;
  /** POI 名称 */
  poiName?: string;
  /** 门店说明 */
  description?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 门店能力（由 feature 位解析） */
  features?: MerchantStoreFeature[];
  /** 门店附件（needAttachments=true 时返回） */
  attachments?: MerchantAttachment[];
}

/** 门店分页 / 列表查询参数 */
export interface MerchantStorePageQuery extends PageParams {
  /** 门店ID */
  id?: number;
  /** 归属商户ID */
  merchantId?: number;
  /** 门店编码（精确匹配） */
  code?: string;
  /** 门店名称（模糊匹配） */
  nameLike?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 所属组织 */
  orgId?: number;
  /** 是否带门店附件 */
  needAttachments?: boolean;
  /** 是否回查归属商户名称 */
  needMerchant?: boolean;
  /** 列表查询最多返回条数（后端默认 200） */
  limitSize?: number;
}

/**
 * 门店新增 / 修改参数
 * @description 审计字段一律不传；编码与 merchantId 仅新增可传
 */
export interface MerchantStoreUpsertParams extends BaseUpsertParams {
  /** 归属商户ID（必填，创建后不可变） */
  merchantId: number;
  /** 门店编码（新增可传，编辑忽略；线下支付渠道门店号） */
  code?: string;
  /** 门店名称（必填） */
  name: string;
  /** 门头图 / Logo */
  logo?: string;
  /** 门店联系人 */
  contactName?: string;
  /** 门店联系电话 */
  phone?: string;
  /** 营业时间 */
  businessHours?: string;
  /** 省 */
  province?: string;
  /** 省编码 */
  provinceCode?: string;
  /** 市 */
  city?: string;
  /** 市编码 */
  cityCode?: string;
  /** 区 / 县 */
  district?: string;
  /** 区 / 县编码 */
  districtCode?: string;
  /** 镇 / 乡 / 街道 */
  town?: string;
  /** 镇编码 */
  townCode?: string;
  /** 详细地址 */
  detail?: string;
  /** 经度 */
  longitude?: number;
  /** 纬度 */
  latitude?: number;
  /** 高德 POI ID */
  poiId?: string;
  /** POI 名称 */
  poiName?: string;
  /** 门店说明 */
  description?: string;
  /** 显示顺序 */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 需要开启的门店能力 */
  enabledFeatures?: MerchantStoreFeature[];
  /** 需要关闭的门店能力（后端按位叠加，未选中的必须显式关闭） */
  disabledFeatures?: MerchantStoreFeature[];
  /** 门店附件全量覆盖：不传不改，空数组清空 */
  attachments?: MerchantAttachmentInput[];
}

/** 门店字典（web-options） */
function merchantStoreWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/**
 * 门店字典（缓存）：statuses / features / usageTypes / fileTypes / refTypes
 */
export function getMerchantStoreWebOptionsApi(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, merchantStoreWebOptionsApi);
}

/** 门店状态下拉选项（含 EnableEnum 内置兜底） */
export async function getMerchantStoreStatusOptions(): Promise<WebOption[]> {
  const groups = await getMerchantStoreWebOptionsApi().catch(() => ({}) as WebOptionGroup);
  return groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS;
}

/** 分页查询门店 */
export async function getMerchantStorePageApi(params: MerchantStorePageQuery) {
  return requestClient.post<PageResult<MerchantStoreDTO>>('/ecs/store/page', params);
}

/** 门店列表（下拉、选择器用） */
export async function getMerchantStoreListApi(params?: MerchantStorePageQuery) {
  return requestClient.post<MerchantStoreDTO[]>('/ecs/store/list', params ?? {});
}

/** 门店详情（含附件与商户名称） */
export async function getMerchantStoreDetailApi(id: number) {
  return requestClient.post<MerchantStoreDTO>('/ecs/store/detail', { id });
}

/** 新增 / 修改门店（幂等 upsert） */
export async function upsertMerchantStoreApi(params: MerchantStoreUpsertParams) {
  return requestClient.post<{ store: MerchantStoreDTO }>('/ecs/store/upsert', params);
}
