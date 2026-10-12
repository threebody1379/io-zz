import type { BaseDTO, EnableStatus, PageParams, PageResult } from '../../common';

import { requestClient } from '#/api/request';

/**
 * MCP Tool（mcp-tool）接口：对接 agent-server /mcp-tool/**（代理前缀 /api/agent → http://localhost:8093）
 * @description MCP Server 下的工具/资源/提示词描述：
 * - 一个 MCP Tool 属于一个 MCP Server（mcpServerId）
 * - type 为 McpToolType 枚举：TOOLS / RESOURCES / PROMPT
 * - inputSchema / outputSchema 为对象型 JSON Schema（additionalProperties 任意）
 * - status 为 EnableStatus 枚举：ENABLE（启用）/ DISABLE（禁用）
 * - 独立页面经 query mcpServerId 直链；主要经 MCP Server 列表「查看 Tools」侧边栏抽屉进入
 */

/** MCP Tool 类型（与后端 McpToolType 枚举对应） */
export type McpToolType = 'TOOLS' | 'RESOURCES' | 'PROMPT';

/** JSON Schema 对象（工具入参/出参定义，结构与后端 inputSchema/outputSchema 对齐） */
export interface McpJsonSchema {
  [key: string]: unknown;
}

/** MCP Tool DTO */
export interface McpToolDTO extends BaseDTO {
  /** 所属 MCP Server ID */
  mcpServerId?: number;
  /** 工具类型 */
  type?: McpToolType;
  /** 工具名称 */
  name?: string;
  /** 工具描述（后端 McpToolDTO.description，无 shortDesc 字段） */
  description?: string;
  /** 入参 JSON Schema */
  inputSchema?: null | McpJsonSchema;
  /** 出参 JSON Schema */
  outputSchema?: null | McpJsonSchema;
  /** 备注 */
  remark?: string;
  /** 启用状态 */
  status?: EnableStatus;
}

/** MCP Tool 分页查询条件 */
export interface McpToolPageQuery extends PageParams {
  /** 所属 MCP Server ID */
  mcpServerId?: number;
  /** 工具名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 工具类型（精确） */
  type?: McpToolType;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/** 分页查询 MCP Tool */
export async function getMcpToolPageApi(params: McpToolPageQuery) {
  return requestClient.post<PageResult<McpToolDTO>>('/agent/mcp-tool/page', params);
}

/** 详情 */
export async function getMcpToolDetailApi(id: number) {
  return requestClient.post<McpToolDTO>('/agent/mcp-tool/detail', { id });
}

/**
 * 展示 tool inputSchema/outputSchema：右键/内联展示 JSON Schema 文本
 * @param schema 对象或 undefined
 * @returns 格式化 JSON 字符串；空则返回 '-'
 */
export function formatMcpSchema(schema: null | McpJsonSchema | undefined): string {
  if (!schema) {
    return '-';
  }
  try {
    return JSON.stringify(schema, null, 2);
  } catch {
    return String(schema);
  }
}