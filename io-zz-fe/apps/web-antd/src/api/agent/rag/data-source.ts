import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';
import type { KnowledgeCollectionDistance } from './collection';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 知识数据源（Knowledge Data Source）模块接口
 * @description 对接 agent-server /rag/knowledge/data-source/**（代理前缀 /api/agent → http://localhost:8093）：
 * - 数据源是向量库等底层存储的连接配置，目前 type 仅支持 QDRANT；url / username / password 为连接凭证。
 * - 标准查询接口 page / list / detail / upsert / web-options 与各 agent 模块同构（POST + JSON body）；
 *   upsert 为幂等新增/修改，业务字段即请求体，operator / 审计字段由后端登录上下文注入，前端不传。
 */
const KNOWLEDGE_DATA_SOURCE_WEB_OPTIONS_PATH = '/agent/rag/knowledge/data-source/web-options';

/** 知识数据源类型（与后端 KnowledgeDataSourceType 枚举对应，目前仅 QDRANT） */
export type KnowledgeDataSourceType = 'QDRANT';

/** 知识数据源 DTO */
export interface KnowledgeDataSourceDTO extends BaseDTO {
  /** 数据源编码（唯一） */
  code?: string;
  /** 数据源名称 */
  name?: string;
  /** 数据源类型 */
  type?: KnowledgeDataSourceType;
  /** 远程访问地址 */
  url?: string;
  /** 用户名 */
  username?: string;
  /** 密码 */
  password?: string;
  /** 启用状态 */
  status?: EnableStatus;
}

/** 知识数据源分页查询条件 */
export interface KnowledgeDataSourcePageQuery extends PageParams {
  /** 数据源编码（精确） */
  code?: string;
  /** 数据源名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 数据源类型（精确） */
  type?: KnowledgeDataSourceType;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 新增/修改知识数据源参数（业务字段，审计字段由后端注入） */
export interface KnowledgeDataSourceUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 数据源编码（可选，后端在新增时自动生成） */
  code?: string;
  /** 数据源名称 */
  name: string;
  /** 数据源类型 */
  type: KnowledgeDataSourceType;
  /** 远程访问地址 */
  url?: string;
  /** 用户名 */
  username?: string;
  /** 密码 */
  password?: string;
  /** 启用状态 */
  status: EnableStatus;
}

/** 分页查询知识数据源 */
export async function getKnowledgeDataSourcePageApi(params: KnowledgeDataSourcePageQuery) {
  return requestClient.post<PageResult<KnowledgeDataSourceDTO>>(
    '/agent/rag/knowledge/data-source/page',
    params,
  );
}

/** 列表（不分页） */
export async function getKnowledgeDataSourceListApi(params?: KnowledgeDataSourcePageQuery) {
  return requestClient.post<KnowledgeDataSourceDTO[]>(
    '/agent/rag/knowledge/data-source/list',
    params ?? {},
  );
}

/** 详情 */
export async function getKnowledgeDataSourceDetailApi(id: number) {
  return requestClient.post<KnowledgeDataSourceDTO>(
    '/agent/rag/knowledge/data-source/detail',
    { id },
  );
}

/** 新增/修改（幂等 upsert） */
export async function upsertKnowledgeDataSourceApi(params: KnowledgeDataSourceUpsertParams) {
  return requestClient.post<{ dataSource: KnowledgeDataSourceDTO }>(
    '/agent/rag/knowledge/data-source/upsert',
    params,
  );
}

/** 查询某数据源下的数据集（集合）名称列表 */
export async function getKnowledgeDataSourceCollectionsApi(params: { code: string }) {
  return requestClient.post<string[]>('/agent/rag/knowledge/data-source/collections', params);
}

/**
 * 向量库中单个 collection 的元信息快照
 * @description 后端 CollectionDetail 固定结构，替代早期的自由 JSON（Map<String, Object>）
 */
export interface KnowledgeDataSourceCollectionDetail {
  /** 数据集（集合）名称，后端不返回，由调用方按请求参数回填 */
  collectionName?: string;
  /** 向量库状态，如 Green / Yellow / Red */
  status?: string;
  /** 已索引的点数 */
  pointsCount?: number;
  /** 段数量 */
  segmentsCount?: number;
  /** 向量维度，由向量库 vectors.size 翻译 */
  embeddingDim?: number;
  /** 距离度量方式，由向量库 vectors.distance 翻译 */
  distance?: KnowledgeCollectionDistance;
}

/** 查看某个数据集（集合）的详情 */
export async function getKnowledgeDataSourceCollectionDetailApi(params: {
  code: string;
  collectionName: string;
}) {
  return requestClient.post<KnowledgeDataSourceCollectionDetail>(
    '/agent/rag/knowledge/data-source/collection/detail',
    params,
  );
}

/** 知识数据源类型内置兜底字典（目前仅 QDRANT） */
const KNOWLEDGE_DATA_SOURCE_TYPE_OPTIONS: WebOption[] = [
  { code: 'QDRANT', name: 'Qdrant' },
];

/** web-options 加载（statuses / types 组） */
function getKnowledgeDataSourceWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(KNOWLEDGE_DATA_SOURCE_WEB_OPTIONS_PATH, {});
}

/** 状态选项（web-options statuses，失败用通用启用/禁用字典兜底） */
export function getKnowledgeDataSourceStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_DATA_SOURCE_WEB_OPTIONS_PATH, getKnowledgeDataSourceWebOptionsApi)
    .then((group) => (group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 数据源类型选项（web-options types，失败用内置字典兜底） */
export function getKnowledgeDataSourceTypeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_DATA_SOURCE_WEB_OPTIONS_PATH, getKnowledgeDataSourceWebOptionsApi)
    .then((group) => (group.types?.length ? group.types : KNOWLEDGE_DATA_SOURCE_TYPE_OPTIONS))
    .catch(() => KNOWLEDGE_DATA_SOURCE_TYPE_OPTIONS);
}
