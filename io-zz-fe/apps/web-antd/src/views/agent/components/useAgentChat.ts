import type {
  AgentUserMsgPart,
  ChatRagReference,
  ChatReq,
  ChatStreamAgent,
  ChatStreamMsg,
  ChatStreamPayload,
} from '#/api';

import { ref } from 'vue';

import {
  extractMsgText,
  formatToolContent,
  isFinalOutput,
  streamChatDebugApi,
} from '#/api';

/**
 * 对话调试（智能体 / 凭证共用）流式会话
 * @description 统一封装消息模型与 SSE 流处理：
 * - 消息按「块」组织（文本 / 工具调用 / 工具返回 / 附件 / 错误 / 中间过程），按发生顺序展示
 * - 新协议（结构化信封 ChatStreamPayload）由 onPayload 消费：按 msgs 片段类型分发；
 *   老协议纯文本增量仍由 onDelta 兜底
 * - agent.finalOutput === false 的产出（如 SEQUENTIAL 链路的中间环节）整段折叠进「中间过程」块，
 *   用户最终只看到 finalOutput 为 true 的结果；错误始终留在最外层，避免被折叠吞掉
 * - 块构建为纯函数并对外导出（appendChatPayload），历史会话回放复用同一套规则
 * - 附件块（file）不由流式事件产生，仅用于回放历史会话时渲染消息 parts
 */

/** 单条内容块（工具块入参 / 返回已分别美化，UI 默认折叠、展开查看明细） */
export type ChatBlock =
  | { kind: 'error'; message: string }
  | { kind: 'file'; part: AgentUserMsgPart }
  /**
   * 知识库引用：本轮回答命中的知识库及其中的文档，默认折叠
   * @description 由后端 rag_reference 片段（流式）或消息的 ragReferences（历史回放）产生
   */
  | { kind: 'reference'; references: ChatRagReference[] }
  /**
   * 中间过程：agent.finalOutput === false 的整段产出，默认折叠
   * @description 同一来源（outputKey / agentCode 相同）的相邻片段持续追加到同一块内
   */
  | { agent: ChatStreamAgent; blocks: ChatBlock[]; kind: 'process' }
  | { kind: 'text'; mimeType?: string; text: string }
  | {
      args?: string;
      detail: string;
      kind: 'tool';
      name?: string;
      phase: 'call' | 'result';
      result?: string;
    };

/** 会话消息 */
export interface ChatMessage {
  /** 内容块（按发生顺序） */
  blocks: ChatBlock[];
  /** 本地自增 ID（列表 key） */
  id: number;
  /** 角色：user 用户 / assistant 助手 */
  role: 'assistant' | 'user';
  /** 状态：streaming 输出中 / done 完成 / error 失败 */
  status: 'done' | 'error' | 'streaming';
}

/** 发起对话时的请求参数（message / threadId / sessionId 由 useAgentChat 注入） */
export type ChatSendParams = Omit<
  ChatReq,
  'message' | 'sessionId' | 'threadId'
>;

/** 生成对话线程标识 */
function createThreadId() {
  return `debug-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
}

/** 取片段中的工具名（content 为对象时取 name / toolName） */
function partToolName(part: ChatStreamMsg): string | undefined {
  if (part.content && typeof part.content === 'object') {
    const value = part.content.name ?? part.content.toolName;
    return typeof value === 'string' ? value : undefined;
  }
  return undefined;
}

/** 按候选键取结构化工具内容中的字段（缺失返回 undefined） */
function pickContent(
  content: Record<string, unknown>,
  keys: string[],
): unknown {
  for (const key of keys) {
    if (content[key] !== undefined && content[key] !== null) {
      return content[key];
    }
  }
  return undefined;
}

/** 输出源标识：优先 outputKey（链路环节），回退 agentCode（顶层智能体） */
function sourceKey(agent?: ChatStreamAgent): string {
  return agent?.outputKey ?? agent?.agentCode ?? '';
}

/** 是否同一输出源（决定中间过程片段是否并入同一个折叠块） */
function sameSource(a: ChatStreamAgent, b: ChatStreamAgent): boolean {
  return sourceKey(a) === sourceKey(b);
}

/* -------------------- 块构建（流式响应 / 历史回放共用，均为纯函数） -------------------- */

/** 追加纯文本增量（与上一个文本块合并，避免碎片化） */
function pushText(blocks: ChatBlock[], delta: string) {
  const last = blocks[blocks.length - 1];
  if (last && last.kind === 'text') {
    last.text += delta;
  } else {
    blocks.push({ kind: 'text', text: delta });
  }
}

/** 追加错误块并置失败（错误恒在最外层，避免被中间过程折叠吞掉） */
function pushError(message: ChatMessage, text: string) {
  message.status = 'error';
  message.blocks.push({ kind: 'error', message: text });
}

/** 追加结构化文本片段（同一 mimeType 的相邻片段合并为一个文本块） */
function pushStreamText(blocks: ChatBlock[], part: ChatStreamMsg) {
  const text = extractMsgText(part.content);
  if (!text) {
    return;
  }
  const last = blocks[blocks.length - 1];
  if (
    last &&
    last.kind === 'text' &&
    (last.mimeType ?? '') === (part.mimeType ?? '')
  ) {
    last.text += text;
    return;
  }
  blocks.push({ kind: 'text', mimeType: part.mimeType, text });
}

/**
 * 追加结构化工具片段
 * @description 入参 / 返回分离，并逐层解开嵌套 JSON 后美化，供 UI 折叠展开查看；
 * 非结构化片段（content 非对象）退回原始文本
 */
function pushTool(
  blocks: ChatBlock[],
  part: ChatStreamMsg,
  phase: 'call' | 'result',
) {
  const payload =
    part.content && typeof part.content === 'object' ? part.content : undefined;
  if (!payload) {
    blocks.push({
      detail: extractMsgText(part.content),
      kind: 'tool',
      name: partToolName(part),
      phase,
    });
    return;
  }
  blocks.push({
    args: formatToolContent(
      pickContent(payload, ['arguments', 'args', 'input', 'params']),
    ),
    detail: '',
    kind: 'tool',
    name: partToolName(part),
    phase,
    result: formatToolContent(
      pickContent(payload, ['result', 'output', 'data', 'content']),
    ),
  });
}

/**
 * 取片段中的知识库引用（content 为 { references: [...] }）
 * @description 引用可能为空（后续版本 / 未命中），此时不建块
 */
function referencesOf(content: ChatStreamMsg['content']): ChatRagReference[] {
  if (!content || typeof content !== 'object') {
    return [];
  }
  const references = content.references;
  return Array.isArray(references) ? (references as ChatRagReference[]) : [];
}

/** 追加知识库引用块 */
function pushReference(blocks: ChatBlock[], part: ChatStreamMsg) {
  const references = referencesOf(part.content);
  if (references.length) {
    blocks.push({ kind: 'reference', references });
  }
}

/**
 * 取承载中间过程的折叠块
 * @description 上一条同为「同一来源的中间过程」时复用（继续追加），否则新建一个折叠块，
 * 保证用户最终只看到 finalOutput 为 true 的结果
 */
function processBlocksOf(
  message: ChatMessage,
  agent: ChatStreamAgent,
): ChatBlock[] {
  const last = message.blocks[message.blocks.length - 1];
  if (last && last.kind === 'process' && sameSource(last.agent, agent)) {
    return last.blocks;
  }
  const process: ChatBlock = { agent, blocks: [], kind: 'process' };
  message.blocks.push(process);
  return process.blocks;
}

/**
 * 消费一条结构化信封（新协议）
 * @description 流式响应与历史会话回放共用：
 * - 片段按 type 分发：error → 错误块（恒在最外层）；tool_call / tool_result → 工具块；其余 → 文本块
 * - agent.finalOutput === false 的产出统一折叠进「中间过程」块，来源变化时新建块以保持顺序
 */
export function appendChatPayload(
  message: ChatMessage,
  payload: ChatStreamPayload,
) {
  const agent = payload.agent;
  // 中间过程 → 折叠块；最终输出 → 直接展示
  const isProcess = !!agent && !isFinalOutput(agent);
  /** 目标块容器（惰性创建，避免空片段产生空的折叠块） */
  const target = (): ChatBlock[] =>
    isProcess && agent ? processBlocksOf(message, agent) : message.blocks;

  for (const part of payload.msgs ?? []) {
    const text = extractMsgText(part.content);
    switch ((part.type ?? '').toLowerCase()) {
      case 'error': {
        pushError(message, text);
        break;
      }
      case 'tool_call': {
        pushTool(target(), part, 'call');
        break;
      }
      case 'tool_result': {
        pushTool(target(), part, 'result');
        break;
      }
      case 'rag_reference': {
        pushReference(target(), part);
        break;
      }
      default: {
        // 空片段不建块，避免出现空的折叠块
        if (text) {
          pushStreamText(target(), part);
        }
      }
    }
  }
}

export function useAgentChat() {
  const messages = ref<ChatMessage[]>([]);
  const sending = ref(false);
  /**
   * 会话线程标识
   * @description 首次对话自动生成；回放历史会话时由调用方改写为该会话的 threadId，
   * 即可在原线程上继续对话。请求时以 threadId（智能体对话）与 sessionId（凭证级调试）双向下发。
   */
  const threadId = ref(createThreadId());

  let abortController: AbortController | undefined;
  let seed = 0;

  /** 中断当前流 */
  function stop() {
    abortController?.abort();
  }

  /** 清空对话并重置会话线程 */
  function clear() {
    stop();
    messages.value = [];
    threadId.value = createThreadId();
  }

  /**
   * 发送一条消息并流式接收回复
   * @param base 请求参数（agentCode / credentialCode / modelCode / systemPrompt 等）
   * @param text 用户输入
   * @param endpoint 前端调试路径（代理前缀 /agent + 后端真实路径）
   */
  async function send(base: ChatSendParams, text: string, endpoint: string) {
    const content = text.trim();
    if (!content || sending.value) {
      return;
    }
    messages.value.push({
      blocks: [{ kind: 'text', text: content }],
      id: ++seed,
      role: 'user',
      status: 'done',
    });
    messages.value.push({
      blocks: [],
      id: ++seed,
      role: 'assistant',
      status: 'streaming',
    });
    const assistant = messages.value[messages.value.length - 1];
    if (!assistant) {
      return;
    }

    sending.value = true;
    const controller = new AbortController();
    abortController = controller;
    const params: ChatReq = {
      ...base,
      message: content,
      // 同一会话标识双向下发：智能体对话取 threadId，凭证级调试取 sessionId
      sessionId: threadId.value,
      threadId: threadId.value,
    };

    try {
      await streamChatDebugApi(
        params,
        {
          onDelta: (delta) => pushText(assistant.blocks, delta),
          // 新协议：结构化信封（role / threadId / agent / msgs）
          onPayload: (payload) => {
            // 服务端下发的 threadId 为准，便于同一线程续聊
            if (payload.threadId) {
              threadId.value = payload.threadId;
            }
            appendChatPayload(assistant, payload);
          },
          // SSE error 事件与流异常都会走到这里（异常随后还会 reject，故 catch 内去重）
          onError: (error) => pushError(assistant, error.message),
          onToolCall: (event) =>
            assistant.blocks.push({
              detail: event.detail,
              kind: 'tool',
              name: event.name,
              phase: 'call',
            }),
          onToolResult: (event) =>
            assistant.blocks.push({
              detail: event.detail,
              kind: 'tool',
              name: event.name,
              phase: 'result',
            }),
        },
        controller.signal,
        endpoint,
      );
      if (assistant.status === 'streaming') {
        assistant.status = 'done';
      }
    } catch (error) {
      // 若已由 onError 记录过错误，则不重复追加
      if (assistant.status !== 'error') {
        pushError(assistant, (error as Error)?.message || '请求失败');
      }
    } finally {
      sending.value = false;
      abortController = undefined;
    }
  }

  return { clear, messages, send, sending, stop, threadId };
}
