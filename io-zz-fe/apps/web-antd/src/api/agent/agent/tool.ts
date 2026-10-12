import type { BaseDTO, EnableStatus, PageParams, PageResult } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 智能体-工具关联（agent-tool）接口：对接 agent-server /agent-tool/**（代理前缀 /api/agent → http://localhost:8093）
 * @description 将一个工具（内置 INNER / MCP / 自定义 TOOL）绑定到某个智能体（agent），可设置优先级与状态。
 * 仅 page / list / detail / upsert（新增或更新，按 id 幂等），无独立删除接口（可通过绑定管理页处理）。
 */

/** 工具来源（与后端 AgentTool.Type 对应） */
export type AgentToolType = 'INNER' | 'MCP' | 'TOOL';

/** 智能体-工具关联 DTO */
export interface AgentToolDTO extends BaseDTO {
  /** 所属智能体 ID */
  agentId?: number;
  /** 工具来源：INNER 本地工具 / MCP MCP 工具 / TOOL 自定义工具 */
  type?: AgentToolType;
  /** 工具名：INNER 为 @Tool 方法名；MCP 为 mcp_tool.name；TOOL 为自定义工具名 */
  toolName?: string;
  /** MCP 工具 ID（MCP 类型有值，INNER / TOOL 为空） */
  mcpToolId?: number;
  /** 自定义工具 ID（TOOL 类型有值，INNER / MCP 为空） */
  toolId?: number;
  /** 优先级，越小越优先 */
  priority?: number;
  /** 状态：ENABLE / DISABLE */
  status?: EnableStatus;
}

/** 绑定/更新智能体工具参数 */
export interface AgentToolBindParams {
  /** 关联 ID：更新时回传，新增不传 */
  id?: number;
  /** 所属智能体 ID */
  agentId: number;
  /** 工具来源：INNER / MCP / TOOL */
  type: AgentToolType;
  /** 工具名：INNER 为 @Tool 方法名；MCP 为 mcp_tool.name；TOOL 为自定义工具名 */
  toolName: string;
  /** MCP 工具 ID（MCP 类型必传，INNER / TOOL 留空） */
  mcpToolId?: number;
  /** 自定义工具 ID（TOOL 类型必传，INNER / MCP 留空） */
  toolId?: number;
  /** 优先级，越小越优先 */
  priority?: number;
  /** 状态：ENABLE / DISABLE（新增默认启用） */
  status?: EnableStatus;
}

/** 分页查询智能体-工具关联 */
export async function getAgentToolPageApi(params: PageParams & { agentId?: number }) {
  return requestClient.post<PageResult<AgentToolDTO>>(
    '/agent/agent-tool/page',
    params,
  );
}

/** 绑定 / 更新智能体工具（新增不传 id，凭 agentId + type + toolName 幂等） */
export async function upsertAgentToolApi(params: AgentToolBindParams) {
  return requestClient.post<{ tool: AgentToolDTO }>(
    '/agent/agent-tool/upsert',
    params,
  );
}
