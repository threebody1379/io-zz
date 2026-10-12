import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOptionGroup,
} from '../../common';

import { cachedWebOptions } from '../../common';
import { requestClient } from '#/api/request';

/**
 * 自定义工具（tool）接口：对接 agent-server /tool/**（代理前缀 /api/agent → http://localhost:8093）
 * @description 用户自定义工具（目前仅 HTTP 类型）：
 * - 类型相关配置统一落在 config JSON 列：HTTP 类型携带 url / method / headers / body
 * - inputSchema / outputSchema 为对象型 JSON Schema
 * - status 为 EnableStatus 枚举：ENABLE（启用）/ DISABLE（禁用）
 * - 支持分页查询、新增/修改（upsert）、详情、web-options、测试调用（call）
 */
export const TOOL_API_PREFIX = '/agent/tool';

/** 自定义工具类型（与后端 Tool.Type 枚举对应，目前仅 HTTP） */
export type ToolType = 'HTTP';

/** JSON Schema 对象（工具入参/出参定义，结构与后端 inputSchema/outputSchema 对齐） */
export interface ToolJsonSchema {
  [key: string]: unknown;
}

/** 自定义工具 DTO */
export interface ToolDTO extends BaseDTO {
  /** 工具名称（租户内按 name+type 唯一） */
  name?: string;
  /** 描述 */
  description?: string;
  /** 工具类型 */
  type?: ToolType;
  /** 类型相关配置（HTTP：url / method / headers / body） */
  config?: null | Record<string, unknown>;
  /** 入参 JSON Schema */
  inputSchema?: null | ToolJsonSchema;
  /** 出参 JSON Schema */
  outputSchema?: null | ToolJsonSchema;
  /** 启用状态 */
  status?: EnableStatus;
}

/** 自定义工具分页查询条件 */
export interface ToolPageQuery extends PageParams {
  /** 工具名称（精确） */
  name?: string;
  /** 工具名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 工具类型（精确） */
  type?: ToolType;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 新增/修改请求（审计字段由后端注入，前端不传） */
export interface ToolUpsertParams {
  /** 主键 ID：修改时必传，新增不传 */
  id?: number;
  /** 工具名称 */
  name?: string;
  /** 描述 */
  description?: string;
  /** 工具类型 */
  type?: ToolType;
  /** 类型相关配置 */
  config?: Record<string, unknown>;
  /** 入参 JSON Schema */
  inputSchema?: ToolJsonSchema;
  /** 出参 JSON Schema */
  outputSchema?: ToolJsonSchema;
  /** 启用状态 */
  status?: EnableStatus;
}

/** 测试调用请求 */
export interface ToolCallParams {
  /** 工具 ID */
  id: number;
  /** 调用入参（Map，序列化为 JSON 传给后端 call） */
  params?: Record<string, unknown>;
}

/** 测试调用返回 */
export interface ToolCallResult {
  /** 工具 ID */
  id?: number;
  /** call 原始结果字符串 */
  result?: string;
}

/** 分页查询自定义工具 */
export async function getToolPageApi(params: ToolPageQuery) {
  return requestClient.post<PageResult<ToolDTO>>(
    `${TOOL_API_PREFIX}/page`,
    params,
  );
}

/** 详情 */
export async function getToolDetailApi(id: number) {
  return requestClient.post<ToolDTO>(`${TOOL_API_PREFIX}/detail`, { id });
}

/**
 * 新增/修改自定义工具
 * @returns 含保存后的工具 DTO（{ tool }）
 */
export async function upsertToolApi(params: ToolUpsertParams) {
  return requestClient.post<{ tool: ToolDTO }>(
    `${TOOL_API_PREFIX}/upsert`,
    params,
  );
}

/** 测试调用：按 id + 入参触发一次 call */
export async function callToolApi(params: ToolCallParams) {
  return requestClient.post<ToolCallResult>(`${TOOL_API_PREFIX}/call`, params);
}

/**
 * 字典选项：types（工具类型）/ statuses（启用状态），同一路径全局仅请求一次
 */
export async function getToolWebOptionsApi() {
  return cachedWebOptions(`${TOOL_API_PREFIX}/web-options`, () =>
    requestClient.post<WebOptionGroup>(`${TOOL_API_PREFIX}/web-options`),
  );
}

/** 格式化 JSON Schema 文本（空值回退 '-'） */
export function formatToolSchema(
  schema: null | ToolJsonSchema | undefined,
): string {
  if (!schema) {
    return '-';
  }
  try {
    return JSON.stringify(schema, null, 2);
  } catch {
    return String(schema);
  }
}

/** 取 config 中的 HTTP url（用于列表展示），无则回退 '-' */
export function toolConfigUrl(config?: null | Record<string, unknown>): string {
  if (!config) {
    return '-';
  }
  const url = config.url;
  return typeof url === 'string' && url ? url : '-';
}
