import type { BaseDTO, EnableStatus, PageParams, PageResult, WebOption } from '../../common';

import { requestClient } from '#/api/request';

/** 模型（Model）：一个凭证（credential）下的能力清单 */

/** 模型类型（与后端 ModelDTO.type 枚举对应） */
export type ProviderModelType = 'CHAT' | 'EMBEDDING' | 'IMAGE' | 'AUDIO' | 'UNKNOWN';

/** 模型能力特性（与后端特性枚举对应） */
export type ProviderModelFeature = 'TOOL_CALL_ENABLED' | 'STREAM_ENABLED';

/** 模型 DTO（对应后端 ModelDTO） */
export interface ProviderModelDTO extends BaseDTO {
  /** 所属凭证 ID（对应 CredentialDTO.id） */
  credentialId?: number;
  /** 模型编码（对外标识，如 gpt-4o） */
  code?: string;
  /** 模型名称 */
  name?: string;
  /** 模型类型 */
  type?: ProviderModelType;
  /** 默认温度 */
  defaultTemperature?: number;
  /** 默认 Top-P */
  defaultTopP?: number;
  /** 最大上下文 tokens */
  maxContextTokens?: number;
  /** 权重（排序/优先级，越大越优先） */
  weight?: number;
  /** 启用状态 */
  status?: EnableStatus;
  /** 能力特性 */
  features?: ProviderModelFeature[];
}

/** 模型分页查询条件（共享 PageReq + 由 DTO 字段推导的筛选） */
export interface ProviderModelPageQuery extends PageParams {
  /** 所属凭证 ID（对应 CredentialDTO.id） */
  credentialId?: number;
  /** 模型名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 模型类型（精确） */
  type?: ProviderModelType;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 新增/修改模型 */
export interface ProviderModelUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 所属凭证 ID（对应 CredentialDTO.id） */
  credentialId: number;
  /** 模型编码 */
  code: string;
  /** 模型名称 */
  name: string;
  /** 模型类型 */
  type: ProviderModelType;
  /** 默认温度 */
  defaultTemperature?: number;
  /** 默认 Top-P */
  defaultTopP?: number;
  /** 最大上下文 tokens */
  maxContextTokens?: number;
  /** 权重 */
  weight?: number;
  /** 启用状态 */
  status: EnableStatus;
  /** 能力特性 */
  features?: ProviderModelFeature[];
}

/** 模型类型内置兜底字典 */
const MODEL_TYPE_OPTIONS: WebOption[] = [
  { code: 'CHAT', name: '对话' },
  { code: 'EMBEDDING', name: '向量嵌入' },
  { code: 'IMAGE', name: '图像' },
  { code: 'AUDIO', name: '音频' },
  { code: 'UNKNOWN', name: '未知' },
];

/** 能力特性内置兜底字典 */
const MODEL_FEATURE_OPTIONS: WebOption[] = [
  { code: 'TOOL_CALL_ENABLED', name: '工具调用' },
  { code: 'STREAM_ENABLED', name: '流式响应' },
];

/** 模型类型下拉选项 */
export function getProviderModelTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(MODEL_TYPE_OPTIONS);
}

/** 模型能力特性下拉选项 */
export function getProviderModelFeatureOptions(): Promise<WebOption[]> {
  return Promise.resolve(MODEL_FEATURE_OPTIONS);
}

/** 分页查询模型 */
export async function getProviderModelPageApi(params: ProviderModelPageQuery) {
  return requestClient.post<PageResult<ProviderModelDTO>>('/agent/model/page', params);
}

/** 列表（不分页） */
export async function getProviderModelListApi(params?: ProviderModelPageQuery) {
  return requestClient.post<ProviderModelDTO[]>('/agent/model/list', params ?? {});
}

/** 详情 */
export async function getProviderModelDetailApi(id: number) {
  return requestClient.post<ProviderModelDTO>('/agent/model/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertProviderModelApi(params: ProviderModelUpsertParams) {
  return requestClient.post<{ model: ProviderModelDTO }>('/agent/model/upsert', params);
}
