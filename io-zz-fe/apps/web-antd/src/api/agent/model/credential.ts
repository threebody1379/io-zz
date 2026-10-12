import type { BaseDTO, EnableStatus, PageParams, PageResult } from '../../common';

import type { ProviderModelDTO } from './model';

import type { VendorDTO } from './vendor';

import { requestClient } from '#/api/request';

/**
 * 模型凭证（Model Credential）模块接口
 * @description 对接 agent-server /model/credential/**（代理前缀 /api/agent → http://localhost:8093）：
 * - 凭证是某「模型厂商（vendor）」下的接入配置，承载厂商关联（vendorId）、备注与 API Key（apiKey）；
 *   与厂商（vendor）、模型（model）构成 厂商 → 凭证 → 模型 三级从属
 *   （后端此前命名为 provider，现统一为 credential）
 * - 与 infra 域一致：查询走 POST + JSON body；分页/列表/详情/upsert/web-options 标准接口
 * - status 为 EnableStatus 枚举：ENABLE（启用）/ DISABLE（禁用）
 * - 分页请求体为共享 PageReq（page / pageSize）；列表/详情为 ListReq（id / code / nameLike / status 等）
 * - upsert 为幂等新增/修改（带 id 更新、不带新增），业务字段即请求体；operator / 审计字段由后端从登录上下文注入，前端不传
 */

/** 模型凭证 DTO（对应后端 ModelCredentialDTO） */
export interface CredentialDTO extends BaseDTO {
  /** 凭证编码（唯一，如 openai） */
  code?: string;
  /** 凭证名称 */
  name?: string;
  /** 所属模型厂商 ID（对应 VendorDTO.id） */
  vendorId?: number;
  /** 备注 */
  remark?: string;
  /** 启用状态 */
  status?: EnableStatus;
  /** API Key */
  apiKey?: string;
  /** 模型列表（挂载子对象，列表接口 needModels=true 时返回） */
  models?: ProviderModelDTO[];
  /** 所属厂商（挂载子对象，详情/列表按需返回） */
  vendor?: VendorDTO;
}

/** 凭证分页查询条件（共享 PageReq + 由 DTO 字段推导的筛选） */
export interface CredentialPageQuery extends PageParams {
  /** 凭证名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 凭证编码（精确） */
  code?: string;
  /** 所属厂商 ID（精确） */
  vendorId?: number;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 凭证列表查询条件（不分页） */
export interface CredentialListQuery {
  /** 凭证编码 */
  code?: string;
  /** 所属厂商 ID */
  vendorId?: number;
  /** 启用状态 */
  status?: EnableStatus;
  /** 是否返回模型列表（智能体配置面板按凭证联动模型时需要） */
  needModels?: boolean;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改凭证（凭证编码 code 由后端生成，前端不传） */
export interface CredentialUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 凭证名称 */
  name: string;
  /** 所属模型厂商 ID */
  vendorId?: number;
  /** 备注 */
  remark?: string;
  /** 启用状态 */
  status: EnableStatus;
  /** API Key（编辑时留空表示不修改） */
  apiKey?: string;
}

/** 远端模型（凭证真实 API 返回的模型，用于一键拉取） */
export interface RemoteModel {
  /** 模型编码 */
  code?: string;
  /** 模型名称 */
  name?: string;
}

/** 分页查询凭证 */
export async function getCredentialPageApi(params: CredentialPageQuery) {
  return requestClient.post<PageResult<CredentialDTO>>('/agent/model/credential/page', params);
}

/** 列表（不分页） */
export async function getCredentialListApi(params?: CredentialListQuery) {
  return requestClient.post<CredentialDTO[]>('/agent/model/credential/list', params ?? {});
}

/** 详情 */
export async function getCredentialDetailApi(id: number) {
  return requestClient.post<CredentialDTO>('/agent/model/credential/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertCredentialApi(params: CredentialUpsertParams) {
  return requestClient.post<{ credential: CredentialDTO }>(
    '/agent/model/credential/upsert',
    params,
  );
}

/** 拉取凭证真实 API 下的远端模型（code / name），用于模型一键录入 */
export async function getCredentialRemoteModelsApi(credentialId: number) {
  return requestClient.post<RemoteModel[]>('/agent/model/credential/remote/models', {
    credentialId,
  });
}
