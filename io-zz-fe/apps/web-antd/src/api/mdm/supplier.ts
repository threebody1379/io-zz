// 供应商主档（md_supplier）模块接口
// 对接 mdm-server /supplier/**（网关前缀 /mdm，服务内路径 /supplier/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：
// - 编码 code 租户内唯一、创建后不可变，未传时由 infra 发号器按场景 MD_SUPPLIER 生成；
// - 更新（含仅改子表）必须回传列表/详情拿到的 version（聚合乐观锁）；
// - 子表 contacts / banks / addresses / attachments 在 upsert 中全量覆盖：
//   传 null 不修改，传空数组清空，传列表即最终集合；
// - 可置空列仅 categoryId / taxNo，清除已有值时通过 updateNullFields 显式声明；
// - taxNo 空串规范化为 NULL；主联系人 / 默认账户 / 默认地址各最多一条（feature 位）；
// - taxNo / phone / email / accountNo / contactPhone 加密存储，只支持等值检索，变更日志快照自动掩码；
// - addresses 为通用地址子表（refType=SUPPLIER），省市区镇名称与编码来自 /region。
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
const OPTIONS_PATH = '/mdm/supplier/web-options';

/** 供应商类型（对应后端 Supplier.SupplierType） */
export type SupplierType = 'GOODS' | 'LOGISTICS' | 'OTHER' | 'SERVICE';

/** 账户类型（对应后端 foundation Bank.AccountType） */
export type SupplierAccountType = 'PRIVATE' | 'PUBLIC';

/** 附件文件类型（对应后端 foundation Attachment.FileTypeEnum，与物料共用） */
export type SupplierFileType = 'DOC' | 'IMAGE' | 'OTHER' | 'VIDEO';

/** 供应商类型内置兜底字典（与后端 SupplierType 中文 desc 对齐） */
export const SUPPLIER_TYPE_OPTIONS: WebOption[] = [
  { code: 'GOODS', name: '物料供应商' },
  { code: 'SERVICE', name: '服务供应商' },
  { code: 'LOGISTICS', name: '物流承运商' },
  { code: 'OTHER', name: '其他' },
];

/** 账户类型内置兜底字典 */
export const SUPPLIER_ACCOUNT_TYPE_OPTIONS: WebOption[] = [
  { code: 'PUBLIC', name: '对公账户' },
  { code: 'PRIVATE', name: '私人账户' },
];

/** 附件文件类型内置兜底字典 */
export const SUPPLIER_FILE_TYPE_OPTIONS: WebOption[] = [
  { code: 'IMAGE', name: '图片' },
  { code: 'VIDEO', name: '视频' },
  { code: 'DOC', name: '文档' },
  { code: 'OTHER', name: '其它' },
];

/** 供应商联系人 */
export interface SupplierContactInput {
  /** 联系人行 ID：修改时透传，新增不传 */
  id?: number;
  /** 联系人姓名（必填） */
  name: string;
  /** 所属部门 */
  department?: string;
  /** 联系电话（加密存储） */
  phone?: string;
  /** 联系邮箱（加密存储） */
  email?: string;
  /** 是否主联系人（每供应商最多一条） */
  isPrimary?: boolean;
  /** 显示顺序 */
  priority?: number;
}

/** 供应商银行账户 */
export interface SupplierBankInput {
  /** 银行账户行 ID：修改时透传，新增不传 */
  id?: number;
  /** 开户银行 */
  bankName?: string;
  /** 开户支行 */
  bankBranch?: string;
  /** 账户名称 */
  accountName?: string;
  /** 银行账号（必填，加密存储） */
  accountNo: string;
  /** 账户类型（缺省 PUBLIC） */
  accountType?: SupplierAccountType;
  /** 是否默认账户（每供应商最多一条） */
  isDefault?: boolean;
  /** 显示顺序 */
  priority?: number;
}

/** 供应商地址（复用 foundation 地址表，refType=SUPPLIER，字段参照 MemberAddress） */
export interface SupplierAddressInput {
  /** 地址行 ID：修改时透传，新增不传 */
  id?: number;
  /** 联系人（必填） */
  contactName: string;
  /** 联系电话（加密存储） */
  contactPhone?: string;
  /** 省 */
  province?: string;
  /** 省编码（region.code） */
  provinceCode?: string;
  /** 市 */
  city?: string;
  /** 市编码（region.code） */
  cityCode?: string;
  /** 区/县 */
  district?: string;
  /** 区/县编码（region.code） */
  districtCode?: string;
  /** 镇/乡/街道 */
  town?: string;
  /** 镇编码（region.code） */
  townCode?: string;
  /** 详细地址（必填） */
  detail: string;
  /** 是否默认地址（每供应商最多一条） */
  isDefault?: boolean;
  /** 显示顺序 */
  priority?: number;
}

/** 供应商附件（复用 foundation 附件表，refType=SUPPLIER） */
export interface SupplierAttachmentInput {
  id?: number;
  name: string;
  fileType?: SupplierFileType;
  url: string;
  priority?: number;
}

/** 变更日志（与物料共用 md_log，refType 支持 SUPPLIER） */
export interface SupplierLogDTO {
  id: number;
  refType?: 'MATERIAL' | 'SUPPLIER';
  refId?: number;
  action?: string;
  summary?: string;
  oldValue?: string;
  newValue?: string;
  creator?: string;
  createTime?: string;
}

/** 供应商实体 */
export interface SupplierDTO extends BaseDTO {
  /** 供应商编码（租户内唯一，创建后不可变） */
  code?: string;
  /** 供应商全称 */
  name: string;
  /** 供应商简称 */
  shortName?: string;
  /** 供应商类型 */
  supplierType?: SupplierType;
  /** 供应商分类 ID（md_category.id，type = SUPPLIER） */
  categoryId?: number;
  /** 统一社会信用代码/税号（加密，脱敏展示） */
  taxNo?: string;
  /** 经营/联系地址 */
  address?: string;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 乐观锁版本号（更新必须回传） */
  version?: number;
  /** 联系人（needContacts=true 时装配） */
  contacts?: SupplierContactInput[];
  /** 银行账户（needBanks=true 时装配） */
  banks?: SupplierBankInput[];
  /** 地址（needAddresses=true 时装配） */
  addresses?: SupplierAddressInput[];
  /** 附件（needAttachments=true 时装配） */
  attachments?: SupplierAttachmentInput[];
  /** 变更日志（needLogs=true 时装配） */
  logs?: SupplierLogDTO[];
}

/** 供应商查询参数 */
export interface SupplierQuery {
  id?: number;
  ids?: number[];
  code?: string;
  codeLike?: string;
  /** 税号精确匹配（加密列等值检索） */
  taxNo?: string;
  supplierType?: SupplierType;
  categoryId?: number;
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name / short_name（OR） */
  keyword?: string;
  /** 是否装配联系人 */
  needContacts?: boolean;
  /** 是否装配银行账户 */
  needBanks?: boolean;
  /** 是否装配地址 */
  needAddresses?: boolean;
  /** 是否装配附件 */
  needAttachments?: boolean;
  /** 是否装配变更日志 */
  needLogs?: boolean;
  limitSize?: number;
}

/** 供应商分页查询参数 */
export interface SupplierPageQuery extends SupplierQuery, PageParams {
  sort?: string[];
}

/** 供应商新增/修改参数 */
export interface SupplierUpsertParams extends BaseUpsertParams {
  /** 供应商编码（新增可留空由后端生成；编辑禁用） */
  code?: string;
  /** 供应商全称（必填） */
  name: string;
  shortName?: string;
  supplierType?: SupplierType;
  categoryId?: number;
  taxNo?: string;
  address?: string;
  remark?: string;
  status?: EnableStatus;
  /** 乐观锁版本号（更新必传） */
  version?: number;
  /** 联系人：null 不改、空数组清空、有值全量覆盖 */
  contacts?: SupplierContactInput[];
  /** 银行账户：同上 */
  banks?: SupplierBankInput[];
  /** 地址：同上 */
  addresses?: SupplierAddressInput[];
  /** 附件：同上 */
  attachments?: SupplierAttachmentInput[];
  /** 需要显式置空的实体属性名（仅 categoryId / taxNo） */
  updateNullFields?: string[];
}

/** 供应商字典（web-options） */
async function supplierWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询供应商 */
export async function getSupplierPageApi(params: SupplierPageQuery) {
  return requestClient.post<PageResult<SupplierDTO>>('/mdm/supplier/page', params);
}

/** 供应商列表 */
export async function getSupplierListApi(params?: SupplierQuery) {
  return requestClient.post<SupplierDTO[]>('/mdm/supplier/list', params ?? {});
}

/** 供应商详情（子表按需装配） */
export async function getSupplierDetailApi(
  id: number,
  params?: Omit<SupplierQuery, 'id'>,
) {
  return requestClient.post<SupplierDTO>('/mdm/supplier/detail', {
    id,
    ...params,
  });
}

/** 新增/修改供应商（幂等 upsert） */
export async function upsertSupplierApi(params: SupplierUpsertParams) {
  return requestClient.post<{ supplier: SupplierDTO }>(
    '/mdm/supplier/upsert',
    params,
  );
}

/** 供应商类型下拉选项 */
export function getSupplierTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, supplierWebOptionsApi)
    .then((groups) =>
      groups.supplierTypes?.length ? groups.supplierTypes : SUPPLIER_TYPE_OPTIONS,
    )
    .catch(() => SUPPLIER_TYPE_OPTIONS);
}

/** 账户类型下拉选项 */
export function getSupplierAccountTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, supplierWebOptionsApi)
    .then((groups) =>
      groups.accountTypes?.length
        ? groups.accountTypes
        : SUPPLIER_ACCOUNT_TYPE_OPTIONS,
    )
    .catch(() => SUPPLIER_ACCOUNT_TYPE_OPTIONS);
}

/** 附件文件类型下拉选项 */
export function getSupplierFileTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, supplierWebOptionsApi)
    .then((groups) =>
      groups.fileTypes?.length ? groups.fileTypes : SUPPLIER_FILE_TYPE_OPTIONS,
    )
    .catch(() => SUPPLIER_FILE_TYPE_OPTIONS);
}

/** 状态下拉选项 */
export function getSupplierStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, supplierWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
