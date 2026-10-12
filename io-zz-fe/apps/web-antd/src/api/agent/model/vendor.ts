import type { BaseDTO, EnableStatus, PageParams, PageResult, WebOption } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 模型厂商（Model Vendor）模块接口
 * @description 对接 agent-server /model/vendor/**（代理前缀 /api/agent → http://localhost:8093）：
 * - 模型厂商是 LLM 服务商（如 OpenAI / Anthropic / 通义千问），承载协议类型、基础接口地址与各类子路径（模型列表 / 对话 / Embedding）、官网等元信息；
 *   厂商与「凭证（credential，原 provider）/ 模型（model）」构成 厂商 → 凭证 → 模型 三级从属
 * - 与 infra 域一致：查询走 POST + JSON body；分页/列表/详情/upsert/web-options 标准接口
 * - status 为 EnableStatus 枚举：ENABLE（启用）/ DISABLE（禁用）
 * - protocolType 为 VendorProtocolType 枚举：OPENAI / ANTHROPIC / DASHSCOPE / VOLC_ARK（火山方舟）
 *   下拉选项由后端 /model/vendor/web-options 下发（枚举直出），未配置路径时后端按协议默认值补齐
 * - 分页请求体为共享 PageReq（page / pageSize）；列表/详情为 ListReq（id / code / nameLike / status 等）
 * - upsert 为幂等新增/修改（带 id 更新、不带新增），业务字段即请求体；operator / 审计字段由后端从登录上下文注入，前端不传
 */

/** 厂商协议类型（与后端 VendorDTO.protocolType 枚举对应） */
export type VendorProtocolType = 'OPENAI' | 'ANTHROPIC' | 'DASHSCOPE' | 'VOLC_ARK';

/** 模型厂商 DTO */
export interface VendorDTO extends BaseDTO {
  /** 厂商编码（唯一，如 openai） */
  code?: string;
  /** 厂商名称 */
  name?: string;
  /** 协议类型 */
  protocolType?: VendorProtocolType;
  /** 基础接口地址（如 https://dashscope.aliyuncs.com/compatible-mode/v1） */
  baseUrl?: string;
  /** 模型列表路径（baseUrl 之上的模型列表端点，如 /models） */
  modelsPath?: string;
  /** 对话路径（baseUrl 之上的对话端点，如 /chat/completions） */
  chatPath?: string;
  /** Embedding 路径（baseUrl 之上的向量端点，如 /embeddings；火山多模态为 /embeddings/multimodal） */
  embeddingPath?: string;
  /** 官网地址 */
  website?: string;
  /** 厂商图标 */
  avatar?: string;
  /** 启用状态 */
  status?: EnableStatus;
}

/** 厂商分页查询条件（共享 PageReq + 由 DTO 字段推导的筛选） */
export interface VendorPageQuery extends PageParams {
  /** 厂商名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 厂商编码（精确） */
  code?: string;
  /** 协议类型（精确） */
  protocolType?: VendorProtocolType;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 厂商列表查询条件（不分页） */
export interface VendorListQuery {
  /** 厂商编码 */
  code?: string;
  /** 协议类型 */
  protocolType?: VendorProtocolType;
  /** 启用状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改厂商 */
export interface VendorUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 厂商编码（唯一） */
  code: string;
  /** 厂商名称 */
  name: string;
  /** 协议类型 */
  protocolType?: VendorProtocolType;
  /** 基础接口地址（如 https://dashscope.aliyuncs.com/compatible-mode/v1） */
  baseUrl?: string;
  /** 模型列表路径（baseUrl 之上的模型列表端点，如 /models） */
  modelsPath?: string;
  /** 对话路径（baseUrl 之上的对话端点，如 /chat/completions） */
  chatPath?: string;
  /** Embedding 路径（baseUrl 之上的向量端点，如 /embeddings；火山多模态为 /embeddings/multimodal） */
  embeddingPath?: string;
  /** 官网地址 */
  website?: string;
  /** 厂商图标 */
  avatar?: string;
  /** 启用状态 */
  status: EnableStatus;
}

/** 协议类型内置兜底字典 */
const VENDOR_PROTOCOL_TYPE_OPTIONS: WebOption[] = [
  { code: 'OPENAI', name: 'OpenAI' },
  { code: 'ANTHROPIC', name: 'Anthropic' },
  { code: 'DASHSCOPE', name: '通义千问 DashScope' },
  { code: 'VOLC_ARK', name: '火山方舟' },
];

/** 协议类型下拉选项（web-options protocolTypes，失败用内置字典兜底） */
export function getVendorProtocolTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(VENDOR_PROTOCOL_TYPE_OPTIONS);
}

/** 分页查询厂商 */
export async function getVendorPageApi(params: VendorPageQuery) {
  return requestClient.post<PageResult<VendorDTO>>('/agent/model/vendor/page', params);
}

/** 列表（不分页） */
export async function getVendorListApi(params?: VendorListQuery) {
  return requestClient.post<VendorDTO[]>('/agent/model/vendor/list', params ?? {});
}

/** 详情 */
export async function getVendorDetailApi(id: number) {
  return requestClient.post<VendorDTO>('/agent/model/vendor/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertVendorApi(params: VendorUpsertParams) {
  return requestClient.post<{ vendor: VendorDTO }>('/agent/model/vendor/upsert', params);
}
