import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../../common';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../../common';

import { requestClient } from '#/api/request';

/**
 * 智能体配置（agent-dsl）接口：对接 agent-server /agent-dsl/**（代理前缀 /api/agent → http://localhost:8093）
 * @description 智能体描述"用哪个模型、以什么形态、挂哪些技能与工具"：
 * - 标准 page / list / detail / upsert / web-options（POST + JSON body）
 * - 技能（AgentSkill）与工具（AgentTool）随主表一起提交：无 id 新增、有 id 更新
 * - **模型相关参数按类型内聚在 config**：systemPrompt / credentialCode / modelCode / temperature / topP
 *   已由主表字段下沉为各类型私有配置（如 REACT 的 systemPrompt/credentialCode/modelCode 等），主表只保留公共字段
 * - web-options 返回 types / saverTypes / features / toolTypes / statuses 五组字典；
 *   types[].ext 下发该类型的配置定义（configClass + fields），详见 ./config.ts
 * - 特性（feature）为位掩码：STREAMING_ENABLED(1) / MEMORY_ENABLED(2) / TOOL_CALL_ENABLED(4)；
 *   响应同时提供 features 字符串数组，优先使用后者
 */

/** 智能体类型（AgentDsl.Type） */
export type AgentDslType =
  | 'REACT'
  | 'FLOW'
  | 'SEQUENTIAL'
  | 'PARALLEL'
  | 'LLM_ROUTING'
  | 'SUPERVISOR'
  | 'LOOP'
  | 'A2A'
  | 'HARNESS';

/** 会话记忆存储介质（AgentDsl.SaverType） */
export type AgentDslSaverType = 'MYSQL' | 'REDIS';

/** 特性位（AgentDsl.Feature） */
export type AgentDslFeature =
  | 'STREAMING_ENABLED'
  | 'MEMORY_ENABLED'
  | 'TOOL_CALL_ENABLED';

/** 子表：智能体-技能关联（AgentSkill） */
export interface AgentSkillItem {
  /** 关联 ID：修改时回传，新增不传 */
  id?: number;
  /** 关联技能 ID（skill.id） */
  skillId?: number;
  /** 优先级，越小越优先（拼装系统提示词按此顺序） */
  priority?: number;
}

/** 子表：智能体-工具关联（AgentTool） */
export interface AgentToolItem {
  /** 关联 ID：修改时回传，新增不传 */
  id?: number;
  /** MCP 工具 ID（MCP 类型有值，INNER 为空） */
  mcpToolId?: number;
  /** 优先级，越小越优先 */
  priority?: number;
  /** 状态：ENABLE / DISABLE（可单独停用某工具） */
  status?: EnableStatus;
  /** 工具名：INNER 为 @Tool 方法名；MCP 为 mcp_tool.name */
  toolName?: string;
  /** 工具来源：INNER 本地工具 / MCP MCP 工具 */
  type?: 'INNER' | 'MCP';
}

/** 子表：智能体-知识库关联（AgentKnowledge） */
export interface AgentKnowledgeItem {
  /** 关联 ID：修改时回传，新增不传 */
  id?: number;
  /** 所属智能体 ID（新增时由顶层 id 决定，子表不允许携带） */
  agentId?: number;
  /** 关联知识库 ID（knowledge.id） */
  knowledgeId?: number;
  /** 知识库编码（冗余字段，由后端按 knowledgeId 回填） */
  knowledgeCode?: string;
  /** 召回数量 topK（绑定时设置，该知识库下所有集合共用；为空取默认值） */
  topK?: number;
  /** 相似度阈值（绑定时设置，低于该值的结果丢弃；为空表示不过滤） */
  similarityThreshold?: number;
}

/** 智能体配置 DTO（继承审计字段） */
export interface AgentDslDTO extends BaseDTO {
  /** 头像/图标地址 */
  avatar?: string;
  /** 智能体编码（租户内唯一，运行时加载标识，创建后不可修改） */
  code?: string;
  /**
   * 类型私有配置（随 type 而异的 JSON 对象）
   * 如 REACT → ReActConfig（systemPrompt / credentialCode / modelCode / temperature / topP / outputSchema）
   */
  config?: Record<string, unknown> | null;
  /** 简介：一句话描述 */
  description?: string;
  /** 特性位掩码 */
  feature?: number;
  /** 启用的特性编码列表（与 feature 位掩码等价，优先使用本字段） */
  features?: string[];
  /** 智能体名称 */
  name?: string;
  /** 会话记忆存储介质 */
  saverType?: AgentDslSaverType;
  /** 技能列表（needSkills = true 时装配） */
  skills?: AgentSkillItem[];
  /** 状态：ENABLE / DISABLE */
  status?: EnableStatus;
  /** 工具列表（needTools = true 时装配） */
  tools?: AgentToolItem[];
  /** 知识库列表（needKnowledges = true 时装配） */
  knowledges?: AgentKnowledgeItem[];
  /** 智能体类型 */
  type?: AgentDslType;
}

/** 分页查询条件 */
export interface AgentDslPageQuery extends PageParams {
  /** 编码（精确） */
  code?: string;
  /** 模型编码 */
  modelCode?: string;
  /** 名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 是否装配技能列表（列表页展示绑定数量时使用） */
  needSkills?: boolean;
  /** 是否装配工具列表（列表页展示绑定数量时使用） */
  needTools?: boolean;
  /** 是否装配知识库列表（列表页展示绑定数量时使用） */
  needKnowledges?: boolean;
  /** 凭证编码 */
  credentialCode?: string;
  /** 状态（精确） */
  status?: EnableStatus;
  /** 智能体类型（精确） */
  type?: AgentDslType;
}

/**
 * 新增/修改参数（与后端 UpsertReq 对齐）
 * @description 支持局部提交：仅改 skills/tools 或解除绑定时，只需 id + 相应字段，
 * name/type 等仅新增（无 id）时必填，故此处设为可选。
 */
export interface AgentDslUpsertParams {
  /** 头像/图标地址 */
  avatar?: string;
  /** 编码（创建后不可修改） */
  code?: string;
  /** 类型私有配置（提交时传对象，空对象表示清空） */
  config?: Record<string, unknown> | null;
  /** 简介 */
  description?: string;
  /** 待解除的技能关联 id（agent_skill.id），传入即删除对应子表记录 */
  disableSkills?: number[];
  /** 待解除的工具关联 id（agent_tool.id），传入即删除对应子表记录 */
  disableTools?: number[];
  /** 知识库项：无 id 新增、有 id 更新（更新项不允许携带 agentId） */
  knowledges?: AgentKnowledgeItem[];
  /** 待解除的知识库关联 id（agent_knowledge.id），传入即删除对应子表记录 */
  disableKnowledges?: number[];
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 名称（新增时必填） */
  name?: string;
  /** 会话记忆存储介质 */
  saverType?: AgentDslSaverType;
  /** 技能项：无 id 新增、有 id 更新（更新项不允许携带 agentId） */
  skills?: AgentSkillItem[];
  /** 状态 */
  status?: EnableStatus;
  /** 工具项：无 id 新增、有 id 更新 */
  tools?: AgentToolItem[];
  /** 类型（新增时必填） */
  type?: AgentDslType;
  /** 停用的特性 */
  disabledFeatures?: AgentDslFeature[];
  /** 启用的特性（与 disabledFeatures 互补，后端据此刷新位掩码） */
  enabledFeatures?: AgentDslFeature[];
}

/** web-options 分组（types / saverTypes / features / toolTypes / statuses） */
export interface AgentDslOptionGroups {
  features: WebOption[];
  saverTypes: WebOption[];
  statuses: WebOption[];
  /** 智能体类型，其 ext 携带该类型的配置定义（configClass + fields） */
  types: WebOption[];
  toolTypes: WebOption[];
}

/** 特性位掩码（与后端 AgentDsl.Feature 对齐） */
export const AGENT_DSL_FEATURE_MASK: Record<AgentDslFeature, number> = {
  STREAMING_ENABLED: 1,
  MEMORY_ENABLED: 2,
  TOOL_CALL_ENABLED: 4,
};

/** 从位掩码解码启用的特性 */
export function decodeFeatures(feature?: number | null): AgentDslFeature[] {
  if (!feature) {
    return [];
  }
  return (Object.keys(AGENT_DSL_FEATURE_MASK) as AgentDslFeature[]).filter(
    (key) => (feature & AGENT_DSL_FEATURE_MASK[key]) !== 0,
  );
}

/**
 * 解析响应中的启用特性
 * @description 后端同时返回 features（字符串数组）与 feature（位掩码），优先取 features，缺失时回退位掩码解码
 */
export function resolveFeatures(
  dto?: null | {
    feature?: number;
    features?: string[];
  },
): AgentDslFeature[] {
  if (dto?.features?.length) {
    return dto.features as AgentDslFeature[];
  }
  return decodeFeatures(dto?.feature);
}

const AGENT_DSL_WEB_OPTIONS_PATH = '/agent/agent-dsl/web-options';

/** 列表查询条件（/agent-dsl/list） */
export interface AgentDslListQuery extends PageParams {
  /** 智能体类型（精确） */
  type?: AgentDslType;
  /** 名称（模糊匹配） */
  nameLike?: string;
  /** 状态（精确） */
  status?: EnableStatus;
}

/** 列表查询智能体（用于子智能体下拉等，返回全量摘要） */
export async function getAgentDslListApi(params: AgentDslListQuery = {}) {
  return requestClient.post<AgentDslDTO[]>('/agent/agent-dsl/list', params);
}

/** 分页查询智能体 */
export async function getAgentDslPageApi(params: AgentDslPageQuery) {
  return requestClient.post<PageResult<AgentDslDTO>>(
    '/agent/agent-dsl/page',
    params,
  );
}

/** 详情（显式请求装配 skills + tools + knowledges，与列表接口对齐） */
export async function getAgentDslDetailApi(id: number) {
  return requestClient.post<AgentDslDTO>('/agent/agent-dsl/detail', {
    id,
    needSkills: true,
    needTools: true,
    needKnowledges: true,
  });
}

/** 新增/修改（幂等 upsert） */
export async function upsertAgentDslApi(params: AgentDslUpsertParams) {
  return requestClient.post<{ agent: AgentDslDTO }>(
    '/agent/agent-dsl/upsert',
    params,
  );
}

/** web-options 加载 */
function getAgentDslWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(AGENT_DSL_WEB_OPTIONS_PATH, {});
}

/** 字典选项（types / saverTypes / features / toolTypes / statuses） */
export async function getAgentDslWebOptions(): Promise<AgentDslOptionGroups> {
  try {
    const group = await cachedWebOptions(
      AGENT_DSL_WEB_OPTIONS_PATH,
      getAgentDslWebOptionsApi,
    );
    return {
      types: group.types ?? [],
      saverTypes: group.saverTypes ?? [],
      features: group.features ?? [],
      toolTypes: group.toolTypes ?? [],
      statuses: group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS,
    };
  } catch {
    return {
      types: [],
      saverTypes: [],
      features: [],
      toolTypes: [],
      statuses: ENABLE_STATUS_OPTIONS,
    };
  }
}

export * from './config';
