import type { BaseDTO, PageParams, PageResult } from '../../common';

import type { AgentDslDTO } from '../agent/dsl';

import { requestClient } from '#/api/request';

/**
 * 智能体-技能关联（agent-skill）接口：对接 agent-server（代理前缀 /api/agent → http://localhost:8093）
 * @description 将一个用户技能（skill）绑定到某个智能体（agent），可设置优先级与上下文参数覆盖。
 * - 查询：/agent-skill/{page,list,detail}
 * - 绑定/更新：走后端 /agent-dsl/upsert 的 skills 子表（无 id 新增、有 id 更新；更新项不允许携带 agentId；
 *   仅提交 skills 即可，无需全量智能体字段）
 * 无独立删除接口（可通过绑定管理页处理）。
 */

/** 智能体-技能关联 DTO */
export interface AgentSkillDTO extends BaseDTO {
  /** 所属智能体 ID */
  agentId?: number;
  /** 关联技能 ID（skill.id） */
  skillId?: number;
  /** 绑定时填入、覆盖 skill 中 context 的上下文参数 */
  context?: unknown[];
  /** 优先级，越小越优先 */
  priority?: number;
}

/** 绑定/更新智能体技能参数 */
export interface AgentSkillBindParams {
  /** 关联 ID：更新时回传，新增不传 */
  id?: number;
  /** 所属智能体 ID */
  agentId: number;
  /** 关联技能 ID（skill.id） */
  skillId: number;
  /** 优先级，越小越优先 */
  priority?: number;
  /** 上下文参数（覆盖 skill 中的 context），不传则沿用 skill 默认 */
  context?: unknown[];
}

/** 分页查询智能体-技能关联 */
export async function getAgentSkillPageApi(params: PageParams & { agentId?: number }) {
  return requestClient.post<PageResult<AgentSkillDTO>>(
    '/agent/agent-skill/page',
    params,
  );
}

/**
 * 绑定 / 更新智能体技能
 * @description 走后端 /agent-dsl/upsert 的 skills 子表：顶层 id 为智能体 ID，skills 数组承载本次变更项。
 * - 无 id 为新增、有 id 为更新；更新项不携带 agentId（由顶层 id 决定所属智能体）
 * - 新增无需全量智能体字段，仅提交 id + skills 即可
 */
export async function upsertAgentSkillApi(params: AgentSkillBindParams) {
  const { id, agentId, skillId, priority, context } = params;
  return requestClient.post<{ agent: AgentDslDTO }>('/agent/agent-dsl/upsert', {
    id: agentId,
    skills: [
      {
        ...(id === undefined ? {} : { id }),
        skillId,
        ...(priority === undefined ? {} : { priority }),
        ...(context === undefined ? {} : { context }),
      },
    ],
  });
}
