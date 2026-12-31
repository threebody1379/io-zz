// 合同主档（md_contract）模块接口
// 对接 mdm-server /contract/**（网关前缀 /mdm，服务内路径 /contract/**）
// 约定：POST + JSON body；upsert 幂等（带 id 更新、不带新增）；审计字段由后端注入，前端不传
// 关键语义：
// - 甲方 partyAOrgId 必须为启用且 orgType=COMPANY 的组织（/mdm/org/list 过滤 orgType）；
// - 乙方按 partyBType 区分：SUPPLIER 引用供应商主档 ID，CUSTOMER 引用客户主档 ID；
// - 合同类型 / 性质由 web-options 下发，缺省 OTHER / MASTER；原始 PDF 为签署原件地址（必须为 .pdf），与附件分开维护；
// - 甲乙双方创建后不可修改；编码 code 租户内唯一，未传时由发号器按场景 MD_CONTRACT 生成；
// - 更新（含仅改附件）必须回传列表/详情拿到的 version（聚合乐观锁）；
// - 附件 attachments 全量覆盖：null 不改、空数组清空、有值即最终集合（refType=CONTRACT）；
// - 可置空属性仅 signDate / startDate / endDate / amount / remark（updateNullFields）；
// - 日期为 yyyy-MM-dd 字符串，金额 number；列表/详情按 ID 批量回填甲方与乙方编码、名称。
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
const OPTIONS_PATH = '/mdm/contract/web-options';

/** 乙方类型（对应后端 Contract.PartyBType） */
export type ContractPartyBType = 'CUSTOMER' | 'SUPPLIER';

/** 合同类型（对应后端 Contract.ContractType） */
export type ContractType = 'OTHER' | 'PURCHASE' | 'SALE' | 'SERVICE';

/** 合同性质（对应后端 Contract.ContractNature） */
export type ContractNature = 'FRAMEWORK' | 'MASTER' | 'OTHER' | 'SUPPLEMENT';

/** 附件文件类型（对应后端 foundation Attachment.FileTypeEnum） */
export type ContractFileType = 'DOC' | 'IMAGE' | 'OTHER' | 'VIDEO';

/** 乙方类型内置兜底字典（与后端 PartyBType 中文 desc 对齐） */
export const CONTRACT_PARTY_B_TYPE_OPTIONS: WebOption[] = [
  { code: 'SUPPLIER', name: '供应商' },
  { code: 'CUSTOMER', name: '客户' },
];

/** 合同类型内置兜底字典（与后端 ContractType 中文 desc 对齐） */
export const CONTRACT_TYPE_OPTIONS: WebOption[] = [
  { code: 'PURCHASE', name: '采购合同' },
  { code: 'SALE', name: '销售合同' },
  { code: 'SERVICE', name: '服务合同' },
  { code: 'OTHER', name: '其他' },
];

/** 合同性质内置兜底字典（与后端 ContractNature 中文 desc 对齐） */
export const CONTRACT_NATURE_OPTIONS: WebOption[] = [
  { code: 'MASTER', name: '主合同' },
  { code: 'SUPPLEMENT', name: '补充协议' },
  { code: 'FRAMEWORK', name: '框架协议' },
  { code: 'OTHER', name: '其他' },
];

/** 附件文件类型内置兜底字典 */
export const CONTRACT_FILE_TYPE_OPTIONS: WebOption[] = [
  { code: 'IMAGE', name: '图片' },
  { code: 'VIDEO', name: '视频' },
  { code: 'DOC', name: '文档' },
  { code: 'OTHER', name: '其它' },
];

/** 合同附件（复用 foundation 附件表，refType=CONTRACT） */
export interface ContractAttachmentInput {
  id?: number;
  name: string;
  fileType?: ContractFileType;
  url: string;
  priority?: number;
}

/** 变更日志（与物料 / 供应商 / 客户 / 店铺共用 md_log，refType 支持 CONTRACT） */
export interface ContractLogDTO {
  id: number;
  refType?: string;
  refId?: number;
  action?: string;
  summary?: string;
  oldValue?: string;
  newValue?: string;
  creator?: string;
  createTime?: string;
}

/** 合同实体 */
export interface ContractDTO extends BaseDTO {
  /** 合同编码（租户内唯一，创建后不可变） */
  code?: string;
  /** 合同名称 */
  name: string;
  /** 合同类型（缺省 OTHER） */
  contractType?: ContractType;
  /** 合同性质（缺省 MASTER） */
  contractNature?: ContractNature;
  /** 原始 PDF 访问地址（签署原件扫描件） */
  originPdfUrl?: string;
  /** 甲方组织 ID（md_org.id，orgType=COMPANY） */
  partyAOrgId?: number;
  /** 甲方组织编码（后端按 partyAOrgId 装配） */
  partyACode?: string;
  /** 甲方组织名称（后端按 partyAOrgId 装配） */
  partyAName?: string;
  /** 乙方类型 */
  partyBType?: ContractPartyBType;
  /** 乙方 ID（供应商或客户主档 ID） */
  partyBId?: number;
  /** 乙方编码（后端按 partyBType + partyBId 装配） */
  partyBCode?: string;
  /** 乙方名称（后端按 partyBType + partyBId 装配） */
  partyBName?: string;
  /** 签订日期（yyyy-MM-dd） */
  signDate?: string;
  /** 生效日期（yyyy-MM-dd） */
  startDate?: string;
  /** 到期日期（yyyy-MM-dd） */
  endDate?: string;
  /** 合同金额 */
  amount?: number;
  /** 备注 */
  remark?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 乐观锁版本号（更新必须回传） */
  version?: number;
  /** 附件（needAttachments=true 时装配，detail 默认装配） */
  attachments?: ContractAttachmentInput[];
  /** 变更日志（needLogs=true 时装配，倒序） */
  logs?: ContractLogDTO[];
}

/** 合同查询参数 */
export interface ContractQuery {
  id?: number;
  ids?: number[];
  code?: string;
  codeLike?: string;
  contractType?: ContractType;
  contractNature?: ContractNature;
  partyAOrgId?: number;
  partyBType?: ContractPartyBType;
  partyBId?: number;
  status?: EnableStatus;
  /** 关键字：同时匹配 code / name（OR） */
  keyword?: string;
  needAttachments?: boolean;
  needLogs?: boolean;
  limitSize?: number;
}

/** 合同分页查询参数 */
export interface ContractPageQuery extends ContractQuery, PageParams {
  sort?: string[];
}

/** 合同新增/修改参数 */
export interface ContractUpsertParams extends BaseUpsertParams {
  /** 新增可留空由后端生成；编辑禁用 */
  code?: string;
  /** 合同名称（必填） */
  name: string;
  contractType?: ContractType;
  contractNature?: ContractNature;
  /** 原始 PDF 地址：必须指向 .pdf 资源；清空用 updateNullFields */
  originPdfUrl?: string;
  partyAOrgId?: number;
  partyBType?: ContractPartyBType;
  partyBId?: number;
  signDate?: string;
  startDate?: string;
  endDate?: string;
  amount?: number;
  remark?: string;
  status?: EnableStatus;
  /** 乐观锁版本号（更新必传） */
  version?: number;
  /** 附件：null 不改、空数组清空、有值全量覆盖 */
  attachments?: ContractAttachmentInput[];
  /** 需要显式置空的实体属性名 */
  updateNullFields?: string[];
}

/** 合同字典（web-options） */
async function contractWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(OPTIONS_PATH);
}

/** 分页查询合同 */
export async function getContractPageApi(params: ContractPageQuery) {
  return requestClient.post<PageResult<ContractDTO>>('/mdm/contract/page', params);
}

/** 合同列表 */
export async function getContractListApi(params?: ContractQuery) {
  return requestClient.post<ContractDTO[]>('/mdm/contract/list', params ?? {});
}

/** 合同详情（附件默认装配；needLogs=true 装配日志） */
export async function getContractDetailApi(
  id: number,
  params?: Omit<ContractQuery, 'id'>,
) {
  return requestClient.post<ContractDTO>('/mdm/contract/detail', {
    id,
    ...params,
  });
}

/** 新增/修改合同（幂等 upsert） */
export async function upsertContractApi(params: ContractUpsertParams) {
  return requestClient.post<{ contract: ContractDTO }>('/mdm/contract/upsert', params);
}

/** 乙方类型下拉选项 */
export function getContractPartyBTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, contractWebOptionsApi)
    .then((groups) =>
      groups.partyBTypes?.length ? groups.partyBTypes : CONTRACT_PARTY_B_TYPE_OPTIONS,
    )
    .catch(() => CONTRACT_PARTY_B_TYPE_OPTIONS);
}

/** 合同类型下拉选项 */
export function getContractTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, contractWebOptionsApi)
    .then((groups) =>
      groups.contractTypes?.length ? groups.contractTypes : CONTRACT_TYPE_OPTIONS,
    )
    .catch(() => CONTRACT_TYPE_OPTIONS);
}

/** 合同性质下拉选项 */
export function getContractNatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, contractWebOptionsApi)
    .then((groups) => (groups.natures?.length ? groups.natures : CONTRACT_NATURE_OPTIONS))
    .catch(() => CONTRACT_NATURE_OPTIONS);
}

/** 附件文件类型下拉选项 */
export function getContractFileTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, contractWebOptionsApi)
    .then((groups) =>
      groups.fileTypes?.length ? groups.fileTypes : CONTRACT_FILE_TYPE_OPTIONS,
    )
    .catch(() => CONTRACT_FILE_TYPE_OPTIONS);
}

/** 状态下拉选项 */
export function getContractStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(OPTIONS_PATH, contractWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
