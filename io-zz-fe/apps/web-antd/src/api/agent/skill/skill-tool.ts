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
 * 技能-工具关联（skill-tool）接口：对接 agent-server /skill-tool/**（代理前缀 /api/agent → http://localhost:8093）
 * @description 将一个工具（内置 INNER / MCP / 自定义 TOOL）绑定到某个技能（skill），可设置优先级与状态：
 * - 标准 page / list / detail / upsert / web-options（POST + JSON body）
 * - 仅新增（不传 id）或更新（传 id），凭 skillId + type + toolName 幂等；无独立删除接口
 * - type 为 SkillToolType 枚举：INNER（内置工具）/ MCP（MCP 工具）/ TOOL（自定义工具）
 * - status 为 EnableStatus 枚举：ENABLE / DISABLE
 * - 技能详情（/skill/detail）携带 needTools 时会装配同一批绑定（SkillDTO.tools）
 */

/** 工具来源（与后端 SkillTool.Type 对应） */
export type SkillToolType = 'INNER' | 'MCP' | 'TOOL';

/** 技能-工具关联 DTO */
export interface SkillToolDTO extends BaseDTO {
  /** 所属技能 ID */
  skillId?: number;
  /** 工具来源：INNER 内置工具 / MCP MCP 工具 / TOOL 自定义工具 */
  type?: SkillToolType;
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

/** 绑定/更新技能工具参数 */
export interface SkillToolBindParams {
  /** 关联 ID：更新时回传，新增不传 */
  id?: number;
  /** 所属技能 ID */
  skillId: number;
  /** 工具来源：INNER / MCP / TOOL */
  type: SkillToolType;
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

/** 工具来源内置兜底字典 */
const SKILL_TOOL_TYPE_OPTIONS: WebOption[] = [
  { code: 'INNER', name: '内置工具' },
  { code: 'MCP', name: 'MCP 工具' },
  { code: 'TOOL', name: '自定义工具' },
];

/** 工具来源下拉选项 */
export function getSkillToolTypeOptions(): Promise<WebOption[]> {
  return Promise.resolve(SKILL_TOOL_TYPE_OPTIONS);
}

const SKILL_TOOL_WEB_OPTIONS_PATH = '/agent/skill-tool/web-options';

function getSkillToolWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(SKILL_TOOL_WEB_OPTIONS_PATH, {});
}

/** 状态选项（web-options statuses，失败用通用启用/禁用字典兜底） */
export function getSkillToolStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SKILL_TOOL_WEB_OPTIONS_PATH, getSkillToolWebOptionsApi)
    .then((group) =>
      group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}

/** 分页查询技能-工具关联 */
export async function getSkillToolPageApi(
  params: PageParams & { skillId?: number },
) {
  return requestClient.post<PageResult<SkillToolDTO>>(
    '/agent/skill-tool/page',
    params,
  );
}

/** 列表（不分页） */
export async function getSkillToolListApi(
  params?: PageParams & { skillId?: number },
) {
  return requestClient.post<SkillToolDTO[]>(
    '/agent/skill-tool/list',
    params ?? {},
  );
}

/** 详情 */
export async function getSkillToolDetailApi(id: number) {
  return requestClient.post<SkillToolDTO>('/agent/skill-tool/detail', { id });
}

/** 绑定 / 更新技能工具（新增不传 id，凭 skillId + type + toolName 幂等） */
export async function upsertSkillToolApi(params: SkillToolBindParams) {
  return requestClient.post<{ tool: SkillToolDTO }>(
    '/agent/skill-tool/upsert',
    params,
  );
}
