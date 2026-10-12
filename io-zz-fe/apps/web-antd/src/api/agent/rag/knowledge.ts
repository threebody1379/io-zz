import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import type { KnowledgeCollectionDTO } from './collection';
import type { KnowledgeDocumentDTO } from './document';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 知识库（Knowledge）模块接口
 * @description 对接 agent-server /rag/knowledge/**（代理前缀 /api/agent → http://localhost:8093）：
 * - 知识库是知识管理的根节点，关联一个数据源（knowledge_data_source.id）并可挂载多个知识集合与文档；
 *   集合（collections）/ 文档（documents）子数组仅在详情/列表显式携带时装配，分页列表一般不返回。
 * - 标准查询接口 page / list / detail / upsert / web-options 与 skill / mcp-server 模块同构（POST + JSON body）；
 *   upsert 为幂等新增/修改（带 id 更新、不带新增），业务字段即请求体，operator / 审计字段由后端登录上下文注入，前端不传。
 */
const KNOWLEDGE_WEB_OPTIONS_PATH = '/agent/rag/knowledge/web-options';

/** 知识库 DTO */
export interface KnowledgeDTO extends BaseDTO {
  /** 关联数据源 ID（knowledge_data_source.id） */
  knowledgeDataSourceId?: number;
  /** 知识库编码（租户内唯一，新增不传则后端随机生成） */
  code?: string;
  /** 知识库名称 */
  name?: string;
  /** 标签 */
  tags?: string[];
  /** 描述 */
  description?: string;
  /** 向量（嵌入）模型凭证编码，关联 credential.code */
  credentialCode?: string;
  /** 向量（嵌入）模型编码，关联 model.code（type=EMBEDDING）；为空时取凭证下默认向量模型 */
  modelCode?: string;
  /** 启用状态 */
  status?: EnableStatus;
  /** 关联的知识集合（详情/列表携带时返回） */
  collections?: KnowledgeCollectionDTO[];
  /** 关联的文档（详情/列表携带时返回） */
  documents?: KnowledgeDocumentDTO[];
}

/** 知识库分页查询条件 */
export interface KnowledgePageQuery extends PageParams {
  /** 知识库编码（精确） */
  code?: string;
  /** 知识库名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 新增/修改知识库参数（业务字段，审计字段由后端注入） */
export interface KnowledgeUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 知识库编码（可选，后端在新增时自动生成） */
  code?: string;
  /** 知识库名称（新增时必填） */
  name?: string;
  /** 描述 */
  description?: string;
  /** 向量（嵌入）模型凭证编码，关联 credential.code */
  credentialCode?: string;
  /** 向量（嵌入）模型编码，关联 model.code（type=EMBEDDING）；为空时取凭证下默认向量模型 */
  modelCode?: string;
  /** 启用状态（新增时必填） */
  status?: EnableStatus;
  /** 标签 */
  tags?: string[];
  /** 关联数据源 ID */
  knowledgeDataSourceId?: number;
}

/** 分页查询知识库 */
export async function getKnowledgePageApi(params: KnowledgePageQuery) {
  return requestClient.post<PageResult<KnowledgeDTO>>('/agent/rag/knowledge/page', params);
}

/** 列表（不分页） */
export async function getKnowledgeListApi(params?: KnowledgePageQuery) {
  return requestClient.post<KnowledgeDTO[]>('/agent/rag/knowledge/list', params ?? {});
}

/** 详情 */
export async function getKnowledgeDetailApi(id: number) {
  return requestClient.post<KnowledgeDTO>('/agent/rag/knowledge/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertKnowledgeApi(params: KnowledgeUpsertParams) {
  return requestClient.post<{ knowledge: KnowledgeDTO }>('/agent/rag/knowledge/upsert', params);
}

/* ----------------------------- 召回（向量检索）测试 ----------------------------- */

/** 单条命中切片 */
export interface KnowledgeRecallHit {
  /** 向量库中的切片 id */
  id?: string;
  /** 相似度得分 */
  score?: number;
  /** 切片文本 */
  text?: string;
  /** 切片元数据（含 documentId 等） */
  metadata?: Record<string, unknown>;
}

/** 单个 Collection 的召回明细 */
export interface KnowledgeRecallCollectionResult {
  /** 向量库中的 collection 名称 */
  collectionName?: string;
  /** 距离度量方式（COSINE / EUCLID / DOT / MANHATTAN 等） */
  collectionDistance?: string;
  /** 命中条数 */
  hitCount?: number;
  /** 该 Collection 召回失败时的错误信息；成功为 null */
  error?: string;
  /** 命中切片列表 */
  hits?: KnowledgeRecallHit[];
}

/** 召回测试响应 */
export interface KnowledgeRecallTestResp {
  /** 知识库 id */
  knowledgeId?: number;
  /** 检索文本 */
  query?: string;
  /** 实际使用的召回条数上限 */
  topK?: number;
  /** 各 Collection 召回明细 */
  results?: KnowledgeRecallCollectionResult[];
}

/** 召回测试请求参数 */
export interface KnowledgeRecallTestParams {
  /** 知识库 id（必填），用于定位数据源 / Collection / 向量模型 */
  knowledgeId?: number;
  /** 限定检索的 Collection id；为空则检索该知识库下全部启用 Collection */
  collectionId?: number;
  /** 检索文本（必填） */
  query?: string;
  /** 召回条数上限，默认 5 */
  topK?: number;
  /** 相似度阈值（0~1），低于该值的结果丢弃；为空表示不过滤 */
  similarityThreshold?: number;
  /** 显式 documentId 过滤（字符串）；与 onlyEnabledDocuments 二选一，显式优先 */
  documentIds?: string[];
  /** 是否仅召回启用文档，默认 false */
  onlyEnabledDocuments?: boolean;
}

/**
 * 召回（向量检索）测试：传入查询文本，在真实向量库上做一次检索，返回命中明细。
 * 与智能体 RAG 检索复用同一套召回实现，保证测试结果与线上行为一致。
 */
export async function recallTestKnowledgeApi(params: KnowledgeRecallTestParams) {
  return requestClient.post<KnowledgeRecallTestResp>(
    '/agent/rag/knowledge/recall-test',
    params,
  );
}

/** web-options 加载（statuses 组） */
function getKnowledgeWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(KNOWLEDGE_WEB_OPTIONS_PATH, {});
}

/** 状态选项（web-options statuses，失败用通用启用/禁用字典兜底） */
export function getKnowledgeStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_WEB_OPTIONS_PATH, getKnowledgeWebOptionsApi)
    .then((group) => (group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
