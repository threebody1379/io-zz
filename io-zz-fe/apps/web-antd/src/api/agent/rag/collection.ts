import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import type { KnowledgeDocumentDTO } from './document';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 知识集合（Knowledge Collection）模块接口
 * @description 对接 agent-server /rag/knowledge/collection/**（代理前缀 /api/agent → http://localhost:8093）：
 * - 集合隶属于「知识库（knowledge）」，是检索的向量分组；embeddingDim（向量维度）/ distance（距离度量方式）
 *   为其向量元信息；召回数量 topK 与相似度阈值改为在「智能体-知识库绑定」上设置。可挂载多个文档（documents 子数组）。
 * - 集合不再单独维护 code，name 即向量库中真实 collection 名称（同一数据源 knowledgeDataSourceId 下唯一）。
 * - 标准查询接口 page / list / detail / upsert / web-options 与各 agent 模块同构（POST + JSON body）；
 *   upsert 为幂等新增/修改，业务字段即请求体，operator / 审计字段由后端登录上下文注入，前端不传。
 */
const KNOWLEDGE_COLLECTION_WEB_OPTIONS_PATH = '/agent/rag/knowledge/collection/web-options';

/** 距离度量内置兜底字典（web-options distances 未返回时使用；不含 OTHER） */
const KNOWLEDGE_COLLECTION_DISTANCE_OPTIONS: WebOption[] = [
  { code: 'COSINE', name: '余弦' },
  { code: 'EUCLID', name: '欧氏距离' },
  { code: 'DOT', name: '点积' },
  { code: 'MANHATTAN', name: '曼哈顿距离' },
];

/** 向量距离度量方式（与后端 KnowledgeCollection.Distance 枚举对应） */
export type KnowledgeCollectionDistance =
  | 'COSINE'
  | 'DOT'
  | 'EUCLID'
  | 'MANHATTAN'
  | 'OTHER';

/** 知识集合 DTO */
export interface KnowledgeCollectionDTO extends BaseDTO {
  /** 所属知识库 ID（knowledge.id） */
  knowledgeId?: number;
  /** 所属向量数据源 ID（knowledge_data_source.id，由所属知识库冗余决定） */
  knowledgeDataSourceId?: number;
  /** 集合名称，即向量库中真实 collection 名称 */
  name?: string;
  /** 标签 */
  tags?: string[];
  /** 向量维度 */
  embeddingDim?: number;
  /** 向量距离度量方式 */
  distance?: KnowledgeCollectionDistance;
  /** 描述 */
  description?: string;
  /** 启用状态 */
  status?: EnableStatus;
  /** 关联的文档（详情/列表携带时返回） */
  documents?: KnowledgeDocumentDTO[];
}

/** 知识集合分页查询条件 */
export interface KnowledgeCollectionPageQuery extends PageParams {
  /** 所属知识库 ID（精确） */
  knowledgeId?: number;
  /** 集合名称（精确） */
  name?: string;
  /** 集合名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 新增/修改知识集合参数（业务字段，审计字段由后端注入） */
export interface KnowledgeCollectionUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 所属知识库 ID（新增时必填） */
  knowledgeId?: number;
  /**
   * 是否在所属知识库关联的向量数据源中新建真实 collection（新增时必传）
   * - true：按 name 新建，此时 embeddingDim / distance 必填
   * - false：复用向量库中已存在的 collection（name 须已存在），后端以其真实元信息回填 distance / embeddingDim
   */
  initCollection?: boolean;
  /** 集合名称（新增时必填，须符合向量库命名规则） */
  name?: string;
  /** 标签 */
  tags?: string[];
  /** 向量距离度量方式（initCollection=true 时必填） */
  distance?: KnowledgeCollectionDistance;
  /** 向量维度（initCollection=true 时必填） */
  embeddingDim?: number;
  /** 描述 */
  description?: string;
  /** 启用状态（新增时必填） */
  status?: EnableStatus;
}

/** 分页查询知识集合 */
export async function getKnowledgeCollectionPageApi(params: KnowledgeCollectionPageQuery) {
  return requestClient.post<PageResult<KnowledgeCollectionDTO>>(
    '/agent/rag/knowledge/collection/page',
    params,
  );
}

/** 列表（不分页） */
export async function getKnowledgeCollectionListApi(params?: KnowledgeCollectionPageQuery) {
  return requestClient.post<KnowledgeCollectionDTO[]>(
    '/agent/rag/knowledge/collection/list',
    params ?? {},
  );
}

/** 详情 */
export async function getKnowledgeCollectionDetailApi(id: number) {
  return requestClient.post<KnowledgeCollectionDTO>('/agent/rag/knowledge/collection/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertKnowledgeCollectionApi(params: KnowledgeCollectionUpsertParams) {
  return requestClient.post<{ collection: KnowledgeCollectionDTO }>(
    '/agent/rag/knowledge/collection/upsert',
    params,
  );
}

/** web-options 加载（statuses / distances 组） */
function getKnowledgeCollectionWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(KNOWLEDGE_COLLECTION_WEB_OPTIONS_PATH, {});
}

/** 状态选项（web-options statuses，失败用通用启用/禁用字典兜底） */
export function getKnowledgeCollectionStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_COLLECTION_WEB_OPTIONS_PATH, getKnowledgeCollectionWebOptionsApi)
    .then((group) => (group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 距离度量选项（web-options distances，失败用内置字典兜底） */
export function getKnowledgeCollectionDistanceOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_COLLECTION_WEB_OPTIONS_PATH, getKnowledgeCollectionWebOptionsApi)
    .then((group) =>
      group.distances?.length ? group.distances : KNOWLEDGE_COLLECTION_DISTANCE_OPTIONS,
    )
    .catch(() => KNOWLEDGE_COLLECTION_DISTANCE_OPTIONS);
}
