import type { BaseDTO, PageParams, PageResult } from '../../common';

import type { AgentDslDTO } from '../agent/dsl';
import type { ChatRagReference, ChatStreamMsg } from '../chat';

import { requestClient } from '#/api/request';

/**
 * 用户会话（agent-user-session）与用户消息（agent-user-msg）接口
 * @description 对接 agent-server（代理前缀 /api/agent → http://localhost:8093）：
 * - 会话：一次对话线程。`threadId` 为运行时线程标识，与对话接口 ChatReq.threadId 对应，
 *   续聊时回传同一 threadId 即可在同一线程继续追加消息
 * - 关联数据按需装配：`needAgent` → AgentUserSessionDTO.agent（智能体名称/编码，用于展示）；
 *   `needMsg` → AgentUserSessionDTO.msgs（会话消息列表，用于渲染对话框）
 * - 消息结构与流式信封同构：`role`（user / assistant）+ `agentCode` / `agentType` /
 *   `outputKey` / `finalOutputKey` + `msgs`（内容片段，type / mimeType / content）；
 *   同一轮对话按环节落多行（如 SEQUENTIAL 的 RA1 / RA2），outputKey == finalOutputKey 的为最终输出
 * - 兼容旧数据：旧结构直接存 `content` 文本 + `parts` 附件，role 为大写 USER / ASSISTANT / TOOL
 * - 仅提供只读查询（page / detail）；消息由对话（SSE 流式）过程中由后端落库
 */

/** 消息角色：新结构为小写 user / assistant，旧数据为大写 USER / ASSISTANT / TOOL */
export type AgentUserMsgRole =
  | 'ASSISTANT'
  | 'TOOL'
  | 'USER'
  | 'assistant'
  | 'user';

/** 附件类型（Part.Type） */
export type AgentUserMsgPartType = 'AUDIO' | 'FILE' | 'IMAGE' | 'VIDEO';

/** 消息附件（Part） */
export interface AgentUserMsgPart {
  /** 附件类型 */
  type?: AgentUserMsgPartType;
  /** MIME 类型（如 image/png） */
  mimeType?: string;
  /** 访问地址 */
  url?: string;
  /** 文件 ID */
  fileId?: string;
  /** 文件名 */
  name?: string;
  /** 文件大小（字节） */
  size?: number;
}

/** 用户消息 DTO */
export interface AgentUserMsgDTO extends BaseDTO {
  /** 产生该条消息的智能体编码（顶层智能体，如 SEQUENTIAL 本身） */
  agentCode?: string;
  /** 产生该条消息的智能体类型：SEQUENTIAL / REACT 等 */
  agentType?: string;
  /** 本次输出的输出键：链路中标识产出该条消息的环节 */
  outputKey?: null | string;
  /**
   * 最终输出的输出键
   * @description 与 outputKey 不同表示该条属中间过程（UI 折叠展示），相同则为最终结果
   */
  finalOutputKey?: null | string;
  /** 所属会话 ID（agent_user_session.id） */
  sessionId?: number;
  /** 会话线程标识（与流式对话的 threadId 一致） */
  threadId?: string;
  /** 角色：user 用户 / assistant 助手（旧数据为大写） */
  role?: AgentUserMsgRole;
  /** 消息内容片段（新结构：与流式信封 msgs 同构） */
  msgs?: ChatStreamMsg[];
  /**
   * 本轮回答命中的知识库引用（由 RAG 召回产生，挂在最终答案那条助手消息上）
   * @description 与流式的 rag_reference 片段同源，历史回看据此渲染引用来源
   */
  ragReferences?: ChatRagReference[];
  /** 文本内容（旧结构，新结构请读 msgs） */
  content?: string;
  /** 附件列表（需展示媒体时读取） */
  parts?: AgentUserMsgPart[];
  /** 特性标记（如 HAS_MEDIA 表示含附件） */
  features?: string[];
}

/** 用户会话 DTO */
export interface AgentUserSessionDTO extends BaseDTO {
  /** 所属智能体 ID */
  agentId?: number;
  /** 所属账号 ID（iam_account.id） */
  accountId?: number;
  /** 运行时线程标识：与对话接口 ChatReq.sessionId 对应，续聊时回传 */
  threadId?: string;
  /** 会话标题 */
  title?: string;
  /** 关联智能体（needAgent=true 时装配） */
  agent?: AgentDslDTO;
  /** 会话消息（needMsg=true 时装配） */
  msgs?: AgentUserMsgDTO[];
}

/** 会话分页查询（PageReq） */
export interface AgentUserSessionPageQuery extends PageParams {
  /** 是否装配关联智能体（AgentUserSessionDTO.agent） */
  needAgent?: boolean;
}

/** 会话详情查询（ListReq） */
export interface AgentUserSessionDetailParams {
  /** 会话 ID */
  id: number;
  /** 是否装配会话消息（AgentUserSessionDTO.msgs） */
  needMsg?: boolean;
}

/** 分页查询用户会话（needAgent=true 时装配关联智能体） */
export async function getAgentUserSessionPageApi(
  params: AgentUserSessionPageQuery,
) {
  return requestClient.post<PageResult<AgentUserSessionDTO>>(
    '/agent/agent-user-session/page',
    params,
  );
}

/** 会话详情（needMsg=true 时同时装配消息列表 msgs） */
export async function getAgentUserSessionDetailApi(
  params: AgentUserSessionDetailParams,
) {
  return requestClient.post<AgentUserSessionDTO>(
    '/agent/agent-user-session/detail',
    params,
  );
}
