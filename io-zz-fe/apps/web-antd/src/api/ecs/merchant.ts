// 商户 / 门店（merchant）模块接口
// 对接 ecs-server /ecs/merchant/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 编码创建后不可变；附件为全量覆盖（null 不改、空数组清空）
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
const OPTIONS_PATH = '/ecs/merchant/web-options';

/** 商户类型（对应后端 Merchant.Type） */
export type MerchantType = 'JOIN' | 'OTHER' | 'SELF';

/** 门店能力（对应后端 Merchant.Feature 特性位） */
export type MerchantFeature = 'DELIVERY' | 'SELF_PICKUP';

/** 附件用途（对应后端 MerchantAttachment.UsageType） */
export type MerchantAttachmentUsageType =
  | 'ENVIRONMENT'
  | 'LICENSE'
  | 'LOGO'
  | 'OTHER'
  | 'PERMIT';

/** 附件文件类型（对应后端 MerchantAttachment.FileType） */
export type MerchantAttachmentFileType = 'IMAGE' | 'VIDEO';

/** 商户附件（merchant_attachment） */
export interface MerchantAttachment {
  /** 附件名称 */
  name?: string;
  /** 附件用途 */
  usageType?: MerchantAttachmentUsageType;
  /** 文件类型：IMAGE / VIDEO */
  fileType: MerchantAttachmentFileType;
  /** 访问地址 */
  url: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 附件录入项
 * @description merchantId 由后端按所属商户设置，前端只传业务字段
 */
export interface MerchantAttachmentInput {
  name?: string;
  usageType?: MerchantAttachmentUsageType;
  fileType: MerchantAttachmentFileType;
  url: string;
  priority?: number;
}

/** 商户 / 门店实体（一商户对应一门店，code 即门店编码） */
export interface MerchantDTO extends BaseDTO {
  /** 商户 / 门店编码（唯一，创建后不可变） */
  code?: string;
  /** 商户 / 门店名称 */
  name: string;
  /** 商户类型 */
  type?: MerchantType;
  /** 门头图 / Logo */
  logo?: string;
  /** 联系人 */
  contactName?: string;
  /** 联系电话 */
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
  /** 高德 POI ID（地图选点选中具体地点时有值） */
  poiId?: string;
  /** POI 名称（地图选点选中的地点名） */
  poiName?: string;
  /** 商户说明 */
  description?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 门店能力（由 feature 位解析） */
  features?: MerchantFeature[];
  /** 附件（needAttachments=true 时返回） */
  attachments?: MerchantAttachment[];
}

/** 商户分页查询参数 */
export interface MerchantPageQuery extends PageParams {
  /** 商户编码（精确匹配） */
  code?: string;
  /** 商户名称（模糊匹配） */
  nameLike?: string;
  /** 商户类型 */
  type?: MerchantType;
  /** 状态 */
  status?: EnableStatus;
  /** 所属组织 */
  orgId?: number;
  /** 是否带附件 */
  needAttachments?: boolean;
}

/**
 * 商户新增 / 修改参数
 * @description 审计字段一律不传（由后端注入）；编码仅新增可传
 */
export interface MerchantUpsertParams extends BaseUpsertParams {
  /** 商户编码（新增可传，编辑忽略） */
  code?: string;
  /** 商户名称（必填） */
  name: string;
  /** 商户类型 */
  type?: MerchantType;
  /** 门头图 / Logo */
  logo?: string;
  /** 联系人 */
  contactName?: string;
  /** 联系电话 */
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
  /** 商户说明 */
  description?: string;
  /** 显示顺序 */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 需要开启的门店能力 */
  enabledFeatures?: MerchantFeature[];
  /** 需要关闭的门店能力（后端按位叠加，未选中的必须显式关闭） */
  disabledFeatures?: MerchantFeature[];
  /** 附件全量覆盖：不传不改，空数组清空 */
  attachments?: MerchantAttachmentInput[];
}

/** 商户字典（web-options） */
function merchantWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/**
 * 商户字典（缓存）：statuses / types / features / usageTypes / fileTypes
 */
export function getMerchantWebOptionsApi(): Promise<WebOptionGroup> {
  return cachedWebOptions(OPTIONS_PATH, merchantWebOptionsApi);
}

/** 商户状态下拉选项（含 EnableEnum 内置兜底） */
export async function getMerchantStatusOptions(): Promise<WebOption[]> {
  const groups = await getMerchantWebOptionsApi().catch(() => ({}) as WebOptionGroup);
  return groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS;
}

/** 分页查询商户 */
export async function getMerchantPageApi(params: MerchantPageQuery) {
  return requestClient.post<PageResult<MerchantDTO>>('/ecs/merchant/page', params);
}

/** 商户列表（下拉、选择器用） */
export async function getMerchantListApi(params?: MerchantPageQuery) {
  return requestClient.post<MerchantDTO[]>('/ecs/merchant/list', params ?? {});
}

/** 商户详情（含附件） */
export async function getMerchantDetailApi(id: number) {
  return requestClient.post<MerchantDTO>('/ecs/merchant/detail', { id });
}

/** 新增 / 修改商户（幂等 upsert） */
export async function upsertMerchantApi(params: MerchantUpsertParams) {
  return requestClient.post<{ merchant: MerchantDTO }>('/ecs/merchant/upsert', params);
}
