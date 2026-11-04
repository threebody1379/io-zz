// 商户主体（merchant）模块接口
// 对接 ecs-server /ecs/merchant/**
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；
// 商户编码创建后不可变；商户级附件（证照）为全量覆盖（null 不改、空数组清空）
// 门店档案见 ./store.ts（一商户多门店）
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

/** 附件归属对象类型（对应后端 MerchantAttachment.RefType） */
export type MerchantAttachmentRefType = 'MERCHANT' | 'STORE';

/** 附件用途（对应后端 MerchantAttachment.UsageType） */
export type MerchantAttachmentUsageType =
  | 'ENVIRONMENT'
  | 'LICENSE'
  | 'LOGO'
  | 'OTHER'
  | 'PERMIT';

/** 附件文件类型（对应后端 MerchantAttachment.FileType） */
export type MerchantAttachmentFileType = 'IMAGE' | 'VIDEO';

/**
 * 商户 / 门店附件（merchant_attachment，仅展示用）
 * @description 附件直接归属某个对象（refType + refId）
 */
export interface MerchantAttachment {
  /** 归属对象类型：MERCHANT / STORE */
  refType?: MerchantAttachmentRefType;
  /** 归属对象ID（merchant.id / merchant_store.id） */
  refId?: number;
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
 * @description refType / refId 由后端按归属设置，前端只传业务字段
 */
export interface MerchantAttachmentInput {
  name?: string;
  usageType?: MerchantAttachmentUsageType;
  fileType: MerchantAttachmentFileType;
  url: string;
  priority?: number;
}

/** 商户主体（结算 / 资质 / 组织归属，一个商户可挂多个门店） */
export interface MerchantDTO extends BaseDTO {
  /** 商户编码（唯一，创建后不可变） */
  code?: string;
  /** 商户名称 */
  name: string;
  /** 商户类型 */
  type?: MerchantType;
  /** 商户联系人 */
  contactName?: string;
  /** 商户联系电话 */
  phone?: string;
  /** 商户说明 */
  description?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
  /** 商户级附件（证照，needAttachments=true 时返回） */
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
  /** 是否带证照附件 */
  needAttachments?: boolean;
  /** 列表查询最多返回条数（后端默认 200） */
  limitSize?: number;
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
  /** 商户联系人 */
  contactName?: string;
  /** 商户联系电话 */
  phone?: string;
  /** 商户说明 */
  description?: string;
  /** 显示顺序 */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 商户级附件全量覆盖：不传不改，空数组清空 */
  attachments?: MerchantAttachmentInput[];
}

/** 商户字典（web-options） */
function merchantWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/**
 * 商户字典（缓存）：statuses / types / usageTypes / fileTypes / refTypes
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

/** 商户详情（含证照附件） */
export async function getMerchantDetailApi(id: number) {
  return requestClient.post<MerchantDTO>('/ecs/merchant/detail', { id });
}

/** 新增 / 修改商户（幂等 upsert） */
export async function upsertMerchantApi(params: MerchantUpsertParams) {
  return requestClient.post<{ merchant: MerchantDTO }>('/ecs/merchant/upsert', params);
}
