import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 知识文档（Knowledge Document）模块接口
 * @description 对接 agent-server /rag/knowledge/document/**（代理前缀 /api/agent → http://localhost:8093）：
 * - 文档挂靠在「知识库（knowledge）」与「知识集合（knowledge_collection）」之下，
 *   通过 knowledgeId / knowledgeCollectionId 关联；title 为文档标题，fileUrl 为文件地址，rawContent 为原始内容。
 * - 文档入库走「下载 → 解析（parserType / parseConfig）→ 分片（chunkStrategy / chunkConfig）→ 向量化」，
 *   解析与分片参数随文档持久化，后端不提供任何全局默认兜底，缺失或非法时文档处理直接置为 FAILED，
 *   故上传/编辑文档时须完整给出。
 * - 标准查询接口 page / list / detail / upsert / web-options 与各 agent 模块同构（POST + JSON body）；
 *   upsert 为幂等新增/修改，业务字段即请求体，operator / 审计字段由后端登录上下文注入，前端不传。
 */
const KNOWLEDGE_DOCUMENT_WEB_OPTIONS_PATH = '/agent/rag/knowledge/document/web-options';

/** 文档处理状态（对应后端 KnowledgeDocument.ProcessingStatus） */
export type KnowledgeDocumentProcessingStatus =
  | 'FAILED'
  | 'PENDING'
  | 'PROCESSED'
  | 'PROCESSING';

/** 内置处理状态字典（web-options 不可用时的兜底，文案与后端 ProcessingStatus.desc 一致） */
const KNOWLEDGE_DOCUMENT_PROCESSING_STATUS_OPTIONS: WebOption[] = [
  { code: 'PENDING', name: '待处理' },
  { code: 'PROCESSING', name: '处理中' },
  { code: 'PROCESSED', name: '已处理' },
  { code: 'FAILED', name: '处理失败' },
];

/** 文档解析器类型（对应后端 ParserType） */
export type KnowledgeDocumentParserType = 'DOCLING' | 'TIKA';

/** 内置解析器字典（web-options 未提供该组，文案与后端 ParserType.desc 一致） */
const KNOWLEDGE_DOCUMENT_PARSER_TYPE_OPTIONS: WebOption[] = [
  { code: 'TIKA', name: 'Apache Tika 本地解析' },
  { code: 'DOCLING', name: 'Docling 远端版面解析' },
];

/** 分片策略（对应后端 ChunkStrategy） */
export type KnowledgeDocumentChunkStrategy =
  | 'RECURSIVE_CHARACTER'
  | 'SENTENCE'
  | 'STRUCTURED'
  | 'TOKEN';

/** 内置分片策略字典（web-options 未提供该组，文案与后端 ChunkStrategy.desc 一致） */
const KNOWLEDGE_DOCUMENT_CHUNK_STRATEGY_OPTIONS: WebOption[] = [
  { code: 'RECURSIVE_CHARACTER', name: '递归字符切分' },
  { code: 'SENTENCE', name: '整句聚合切分' },
  { code: 'STRUCTURED', name: '结构化标签切分' },
  { code: 'TOKEN', name: '固定 Token 滑窗切分' },
];

/**
 * 解析参数（对应后端 ParseConfig）
 * @description 随文档持久化，解析时直接传入：TIKA 本地解析无外部参数可整体不传；
 * DOCLING 必填 doclingBaseUrl，缺失时解析失败。
 */
export interface KnowledgeDocumentParseConfig {
  /** Docling Bearer Token，可为空 */
  doclingApiKey?: string;
  /** Docling 远端服务地址，DOCLING 时必填 */
  doclingBaseUrl?: string;
  /** 连接超时（秒） */
  connectTimeoutSeconds?: number;
  /** 是否开启 OCR（扫描件 / 图片页） */
  ocr?: boolean;
  /** 读取超时（秒），版面解析较慢 */
  readTimeoutSeconds?: number;
}

/**
 * 分片参数（对应后端 ChunkConfig）
 * @description 片长与重叠必填且须满足 0 <= overlap < chunkSize；
 * TOKEN 策略单位为 Token 数，其余策略为字符数。
 */
export interface KnowledgeDocumentChunkConfig {
  /** 单片目标大小（TOKEN 策略为 Token 数，其余为字符数） */
  chunkSize?: number;
  /** 片间重叠大小（单位同 chunkSize） */
  overlap?: number;
}

/** 知识文档 DTO */
export interface KnowledgeDocumentDTO extends BaseDTO {
  /** 所属知识库 ID（knowledge.id） */
  knowledgeId?: number;
  /** 所属知识集合 ID（knowledge_collection.id） */
  knowledgeCollectionId?: number;
  /** 文档标题 */
  title?: string;
  /** 文件地址 */
  fileUrl?: string;
  /** 原始内容 */
  rawContent?: string;
  /** 启用状态 */
  status?: EnableStatus;
  /** 处理状态（PENDING 待处理 / PROCESSING 处理中 / PROCESSED 已处理 / FAILED 处理失败） */
  processingStatus?: KnowledgeDocumentProcessingStatus;
  /** 解析器类型（TIKA 本地 / DOCLING 远端版面） */
  parserType?: KnowledgeDocumentParserType;
  /** 分片策略 */
  chunkStrategy?: KnowledgeDocumentChunkStrategy;
  /** 解析参数（DOCLING 的远端地址 / apiKey / OCR / 超时等） */
  parseConfig?: KnowledgeDocumentParseConfig;
  /** 分片参数（片长与重叠） */
  chunkConfig?: KnowledgeDocumentChunkConfig;
}

/** 知识文档分页查询条件 */
export interface KnowledgeDocumentPageQuery extends PageParams {
  /** 所属知识库 ID（精确） */
  knowledgeId?: number;
  /** 所属知识集合 ID（精确） */
  knowledgeCollectionId?: number;
  /** 文档标题（模糊匹配，titleLike） */
  titleLike?: string;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 新增/修改知识文档参数（业务字段，审计字段由后端注入） */
export interface KnowledgeDocumentUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 所属知识库 ID */
  knowledgeId?: number;
  /** 所属知识集合 ID */
  knowledgeCollectionId?: number;
  /** 文档标题 */
  title?: string;
  /** 文件地址 */
  fileUrl?: string;
  /** 原始内容 */
  rawContent?: string;
  /** 启用状态（新增时必填） */
  status?: EnableStatus;
  /** 解析器类型（必填，缺失时文档解析失败） */
  parserType?: KnowledgeDocumentParserType;
  /** 分片策略（必填，缺失时文档分片失败） */
  chunkStrategy?: KnowledgeDocumentChunkStrategy;
  /** 解析参数（DOCLING 时必填 doclingBaseUrl） */
  parseConfig?: KnowledgeDocumentParseConfig;
  /** 分片参数（片长与重叠，必填且须满足 0 <= overlap < chunkSize） */
  chunkConfig?: KnowledgeDocumentChunkConfig;
}

/** 分页查询知识文档 */
export async function getKnowledgeDocumentPageApi(params: KnowledgeDocumentPageQuery) {
  return requestClient.post<PageResult<KnowledgeDocumentDTO>>(
    '/agent/rag/knowledge/document/page',
    params,
  );
}

/** 列表（不分页） */
export async function getKnowledgeDocumentListApi(params?: KnowledgeDocumentPageQuery) {
  return requestClient.post<KnowledgeDocumentDTO[]>(
    '/agent/rag/knowledge/document/list',
    params ?? {},
  );
}

/** 详情 */
export async function getKnowledgeDocumentDetailApi(id: number) {
  return requestClient.post<KnowledgeDocumentDTO>('/agent/rag/knowledge/document/detail', { id });
}

/**
 * 重新解析文档
 * @description POST /agent/rag/knowledge/document/reprocess：仅处理失败（FAILED）的文档可重新解析，
 * 由 AddDocumentHandler 同步执行下载 → 解析 → 切片 → 向量化写入 Collection，返回文档最新处理状态
 */
export async function reprocessKnowledgeDocumentApi(id: number) {
  return requestClient.post<KnowledgeDocumentDTO>(
    '/agent/rag/knowledge/document/reprocess',
    { id },
  );
}

/** 新增/修改（幂等 upsert） */
export async function upsertKnowledgeDocumentApi(params: KnowledgeDocumentUpsertParams) {
  return requestClient.post<{ document: KnowledgeDocumentDTO }>(
    '/agent/rag/knowledge/document/upsert',
    params,
  );
}

/** web-options 加载（statuses 组） */
function getKnowledgeDocumentWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(KNOWLEDGE_DOCUMENT_WEB_OPTIONS_PATH, {});
}

/** 状态选项（web-options statuses，失败用通用启用/禁用字典兜底） */
export function getKnowledgeDocumentStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_DOCUMENT_WEB_OPTIONS_PATH, getKnowledgeDocumentWebOptionsApi)
    .then((group) => (group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 处理状态选项（web-options processingStatuses，失败用内置字典兜底） */
export function getKnowledgeDocumentProcessingStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(KNOWLEDGE_DOCUMENT_WEB_OPTIONS_PATH, getKnowledgeDocumentWebOptionsApi)
    .then((group) =>
      group.processingStatuses?.length
        ? group.processingStatuses
        : KNOWLEDGE_DOCUMENT_PROCESSING_STATUS_OPTIONS,
    )
    .catch(() => KNOWLEDGE_DOCUMENT_PROCESSING_STATUS_OPTIONS);
}

/**
 * 解析器类型选项
 * @description 后端 web-options 暂未返回 parserTypes 组，直接使用内置字典（与 ParserType.desc 一致）
 */
export function getKnowledgeDocumentParserTypeOptions(): WebOption[] {
  return KNOWLEDGE_DOCUMENT_PARSER_TYPE_OPTIONS;
}

/**
 * 分片策略选项
 * @description 后端 web-options 暂未返回 chunkStrategies 组，直接使用内置字典（与 ChunkStrategy.desc 一致）
 */
export function getKnowledgeDocumentChunkStrategyOptions(): WebOption[] {
  return KNOWLEDGE_DOCUMENT_CHUNK_STRATEGY_OPTIONS;
}
