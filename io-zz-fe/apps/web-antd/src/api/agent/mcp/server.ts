import type { BaseDTO, EnableStatus, PageParams, PageResult, WebOption } from '../../common';

import type { McpToolDTO } from './tool';

import { requestClient } from '#/api/request';

/**
 * MCP Server（mcp-server）接口：对接 agent-server /mcp-server/**（代理前缀 /api/agent → http://localhost:8093）
 * @description MCP（Model Context Protocol）服务器注册管理：
 * - 一个 MCP Server 下可挂载多个 tools（McpToolDTO），列表接口可携带 tools 子数组
 * - type 为 McpServerType 枚举：SSE / STREAMABLE_HTTP / STDIO
 * - healthStatus 为 McpServerHealth 枚举：UNKNOWN / ONLINE / OFFLINE
 * - status 为 EnableStatus 枚举：ENABLE（启用）/ DISABLE（禁用）
 * - 查询/分页/详情/upsert/web-options 标准接口，与 provider 模块同构
 */

/** MCP Server 类型（与后端 McpServerType 枚举对应） */
export type McpServerType = 'SSE' | 'STREAMABLE_HTTP' | 'STDIO';

/** MCP Server 健康状态（与后端 McpServerHealth 枚举对应） */
export type McpServerHealth = 'UNKNOWN' | 'ONLINE' | 'OFFLINE';

/** MCP Server DTO */
export interface McpServerDTO extends BaseDTO {
  /** 服务器编码（唯一） */
  code?: string;
  /** 服务器名称 */
  name?: string;
  /** 连接方式类型 */
  type?: McpServerType;
  /** 远程访问地址（SSE / STREAMABLE_HTTP 使用） */
  url?: string;
  /** 端点路径 */
  endpoint?: string;
  /** 启动命令（STDIO 使用） */
  command?: string;
  /** 启动命令参数（STDIO 使用，JSON 字符串） */
  args?: string;
  /** 简短描述 */
  shortDesc?: string;
  /** 最近一次健康检查结果 */
  healthStatus?: McpServerHealth;
  /** 最近一次健康检查时间 */
  lastHealthCheckTime?: string;
  /** 备注 */
  remark?: string;
  /** 启用状态 */
  status?: EnableStatus;
  /** 挂载的 tools（列表接口携带时返回） */
  tools?: McpToolDTO[];
}

/** MCP Server 分页查询条件 */
export interface McpServerPageQuery extends PageParams {
  /** 服务器名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 服务器编码（精确） */
  code?: string;
  /** 连接类型（精确） */
  type?: McpServerType;
  /** 健康状态（精确） */
  healthStatus?: McpServerHealth;
  /** 启用状态（精确） */
  status?: EnableStatus;
  /** 是否返回 tools 子数组 */
  needTools?: boolean;
}

/** MCP Server 新增/修改参数（业务字段，审计字段由后端注入） */
export interface McpServerUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 服务器编码（可选，后端在新增时自动生成） */
  code?: string;
  /** 服务器名称 */
  name: string;
  /** 连接类型 */
  type: McpServerType;
  /** 远程访问地址 */
  url?: string;
  /** 端点路径 */
  endpoint?: string;
  /** 启动命令 */
  command?: string;
  /** 启动命令参数（JSON 字符串） */
  args?: string;
  /** 简短描述 */
  shortDesc?: string;
  /** 备注 */
  remark?: string;
  /** 启用状态 */
  status: EnableStatus;
}

/** MCP Server 类型内置兜底字典 */
const MCP_SERVER_TYPE_OPTIONS: WebOption[] = [
  { code: 'SSE', name: 'SSE' },
  { code: 'STREAMABLE_HTTP', name: 'Streamable HTTP' },
  { code: 'STDIO', name: 'STDIO' },
];

/** MCP Server 健康状态内置兜底字典 */
const MCP_SERVER_HEALTH_OPTIONS: WebOption[] = [
  { code: 'UNKNOWN', name: '未知' },
  { code: 'ONLINE', name: '在线' },
  { code: 'OFFLINE', name: '离线' },
];

/** MCP Server 类型下拉选项（web-options，失败用内置字典兜底） */
export function getMcpServerTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(MCP_SERVER_TYPE_OPTIONS);
}

/** MCP Server 健康状态下拉选项（web-options，失败用内置字典兜底） */
export function getMcpServerHealthOptions(): Promise<WebOption[]> {
  return Promise.resolve(MCP_SERVER_HEALTH_OPTIONS);
}

/** 分页查询 MCP Server */
export async function getMcpServerPageApi(params: McpServerPageQuery) {
  return requestClient.post<PageResult<McpServerDTO>>('/agent/mcp-server/page', params);
}

/** 列表（不分页） */
export async function getMcpServerListApi(params?: McpServerPageQuery) {
  return requestClient.post<McpServerDTO[]>('/agent/mcp-server/list', params ?? {});
}

/** 详情 */
export async function getMcpServerDetailApi(id: number) {
  return requestClient.post<McpServerDTO>('/agent/mcp-server/detail', { id });
}

/** 新增/修改（幂等 upsert） */
export async function upsertMcpServerApi(params: McpServerUpsertParams) {
  return requestClient.post<{ server: McpServerDTO }>('/agent/mcp-server/upsert', params);
}

/** 同步 Tools（从远端 MCP Server 拉取最新工具列表） */
export async function refreshMcpServerToolApi(id: number) {
  return requestClient.post<unknown>('/agent/mcp-server/tool/refresh', { id });
}
