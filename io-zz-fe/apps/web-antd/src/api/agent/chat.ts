import { useAppConfig } from '@vben/hooks';
import { useAccessStore } from '@vben/stores';

/**
 * 对话调试（Agent Chat）模块接口
 * @description 对接 agent-server 的智能体/凭证对话（代理前缀 /api/agent → http://localhost:8093）：
 * - 该接口为 SSE（text/event-stream）流式响应，事件类型（与后端 EventType 对应）：
 *   `delta` 增量文本 / `tool_call` 工具调用 / `tool_result` 工具返回 / `error` 错误 / `done` 结束
 *   （done 的 data 通常为 [DONE]）
 * - 流式负载为结构化 JSON 信封（ChatStreamPayload）：
 *   `{ role, threadId, agent: { agentCode, type, outputAgentCode, outputAgent }, msgs: [{ type, mimeType, content }] }`
 *   其中 msgs 为片段列表（type=delta 为增量文本，文本内容取 content.message；mimeType 非 text/plain 时按源码展示）
 *   ——无法按信封解析时（老协议纯文本增量）自动回退，保证新旧协议都能正常渲染
 * - 浏览器 EventSource 只支持 GET，故本模块改用 fetch + ReadableStream 手动解析 SSE 帧，
 *   并复用 iam 登录令牌（后端 @IgnoreAuth，可匿名访问，携带令牌无副作用）
 * - 两个端点的请求体各取所需（本类型为并集，多余字段后端忽略）：
 *   智能体 `/agent/chat/stream/debug`：threadId（会话线程标识，续聊回传原值）+ message + agentCode
 *   凭证 `/model/chat/stream/debug`：sessionId + message + credentialCode + modelCode + systemPrompt
 * - credentialCode 决定使用哪个凭证（及其 base-url / 模型），modelCode 为空时由后端选默认模型
 */

/** 对话请求体（对应后端 ChatReq：智能体 / 凭证两级调试共用结构，按端点取用各自字段） */
export interface ChatReq {
  /**
   * 会话线程标识（智能体对话必传）
   * @description 定位/续接会话线程：首次对话由前端生成，续聊时回传历史会话的 threadId，
   *   即可在同一线程继续追加消息（后端据此落库到对应 `agent_user_session`）
   */
  threadId?: string;
  /** 会话标识（凭证级调试用，前端自生成，后端仅用于日志） */
  sessionId?: string;
  /** 用户问题（必填） */
  message: string;
  /** 系统提示词（留空则后端使用默认提示词） */
  systemPrompt?: string;
  /** 智能体编码（智能体对话必传，由智能体决定凭证与模型） */
  agentCode?: string;
  /** 凭证编码（凭证级调试必填；智能体对话可不传） */
  credentialCode?: string;
  /** 模型编码（留空由后端按凭证选择可用模型） */
  modelCode?: string;
}

/** 工具事件载荷（tool_call / tool_result 的 data 解析结果） */
export interface ChatToolEvent {
  /** 工具名（尽力从 data JSON 解析 name / toolName 等，缺失则空） */
  name?: string;
  /** 工具入参或返回明细（解析 arguments / result 等，缺失回退原始文本） */
  detail: string;
  /** 原始 data 文本 */
  raw: string;
}

/** 知识库引用中的单个命中文档（对应后端 RagReference.DocumentRef） */
export interface ChatRagDocumentRef {
  /** 文档 ID（knowledge_document.id，向量 metadata 的 documentId） */
  documentId?: string;
  /** 文档标题（后端未装配标题时为 undefined） */
  title?: string;
  /** 命中切片所属 Collection ID */
  collectionId?: number;
  /** 命中切片所属 Collection 名称 */
  collectionName?: string;
  /** 该文档的最佳命中得分 */
  score?: number;
  /** 该文档命中的切片条数 */
  hitCount?: number;
}

/** 单个知识库的命中引用（对应后端 RagReference） */
export interface ChatRagReference {
  /** 知识库 ID */
  knowledgeId?: number;
  /** 知识库名称 */
  knowledgeName?: string;
  /** 本轮在该知识库中命中的文档（按最佳得分降序） */
  documents?: ChatRagDocumentRef[];
}

/** SSE 流式消息片段（结构化信封 msgs[] 的元素） */
export interface ChatStreamMsg {
  /**
   * 片段类型
   * @description delta 增量文本（其余类型按文本兜底，error 由上层判为错误）
   */
  type?: string;
  /** 内容 MIME：text/plain 普通文本，其余（如 application/json）按源码块展示 */
  mimeType?: string;
  /** 片段内容：多为对象（文本取 message 字段），也可能直接为字符串 */
  content?: Record<string, unknown> | string;
}

/** 产生该片段的智能体元信息（多智能体链路由此区分来源） */
export interface ChatStreamAgent {
  /** 智能体编码（顶层的智能体，如 SEQUENTIAL 本身） */
  agentCode?: string;
  /** 智能体类型：REACT / SEQUENTIAL / FLOW 等 */
  type?: string;
  /** 本次输出的输出键：链路中标识产出该段内容的环节（如 SEQUENTIAL 的某个子智能体） */
  outputKey?: string;
  /** 最终输出的输出键：outputKey 与之相同即为最终结果 */
  finalOutputKey?: string;
  /**
   * 是否为最终输出
   * @description false 表示该段属于中间过程（如 SEQUENTIAL 链路的中间环节），UI 折叠展示，
   * 最终只把 true 的内容作为答案呈现
   */
  finalOutput?: boolean;
  /** @deprecated 旧协议：实际输出结果的子智能体编码，改用 outputKey */
  outputAgentCode?: string | null;
  /** @deprecated 旧协议：是否为最终输出智能体，改用 finalOutput */
  outputAgent?: boolean;
}

/** SSE 结构化消息信封 */
export interface ChatStreamPayload {
  /** 消息角色：assistant / user 等 */
  role?: string;
  /** 会话线程标识 */
  threadId?: string;
  /** 来源智能体元信息 */
  agent?: ChatStreamAgent;
  /** 消息片段列表 */
  msgs?: ChatStreamMsg[];
}

/** 从 JSON 对象中按候选键取字符串值（对象/数组序列化为多行 JSON） */
function pickString(
  obj: Record<string, unknown>,
  keys: string[],
): string | undefined {
  for (const key of keys) {
    const value = obj[key];
    if (typeof value === 'string') {
      return value;
    }
    if (value !== undefined && value !== null && typeof value === 'object') {
      try {
        return JSON.stringify(value, null, 2);
      } catch {
        return String(value);
      }
    }
  }
  return undefined;
}

/**
 * 解析工具事件（tool_call / tool_result）的 data 文本
 * @description data 可能为 JSON（含工具名与入参/结果），也可能为纯文本；解析失败时按纯文本展示
 */
export function parseChatToolEvent(raw: string): ChatToolEvent {
  const text = raw ?? '';
  const trimmed = text.trim();
  if (trimmed.startsWith('{')) {
    try {
      const obj = JSON.parse(trimmed) as Record<string, unknown>;
      if (obj && typeof obj === 'object' && !Array.isArray(obj)) {
        const name = pickString(obj, ['name', 'toolName', 'tool', 'function']);
        const detail =
          pickString(obj, [
            'arguments',
            'args',
            'input',
            'params',
            'result',
            'output',
            'content',
            'message',
            'text',
          ]) ?? text;
        return { detail, name, raw: text };
      }
    } catch {
      // 非 JSON，回退纯文本
    }
  }
  return { detail: text, raw: text };
}

/**
 * 判断该段输出是否为最终输出
 * @description 优先取 finalOutput；缺失时回退比较 outputKey 与 finalOutputKey，
 * 再回退旧协议 outputAgent；均缺失按最终输出处理（如 REACT 单智能体场景）
 */
export function isFinalOutput(agent?: ChatStreamAgent): boolean {
  if (!agent) {
    return true;
  }
  if (typeof agent.finalOutput === 'boolean') {
    return agent.finalOutput;
  }
  if (agent.outputKey && agent.finalOutputKey) {
    return agent.outputKey === agent.finalOutputKey;
  }
  if (typeof agent.outputAgent === 'boolean') {
    return agent.outputAgent;
  }
  return true;
}

/**
 * 提取片段文本
 * @description content 为字符串直接返回；为对象时按 message / text / content / delta 等候选键取值，
 * 均取不到时序列化为多行 JSON，避免内容丢失
 */
export function extractMsgText(content: ChatStreamMsg['content']): string {
  if (content === undefined || content === null) {
    return '';
  }
  if (typeof content === 'string') {
    return content;
  }
  const picked = pickString(content, [
    'message',
    'text',
    'content',
    'delta',
    'output',
    'result',
  ]);
  if (picked !== undefined) {
    return picked;
  }
  try {
    return JSON.stringify(content, null, 2);
  } catch {
    return String(content);
  }
}

/**
 * 逐层解开嵌套 JSON 字符串
 * @description 兼容 MCP / 工具返回的多层包裹（如 `[{"text":"{\"city\":\"成都市\"}"}]`）：
 * 字符串先尝试 JSON.parse，数组若全为 `{ text }` 文本块则拼接后再解析，最多 4 层
 */
function unwrapNestedJson(value: unknown, depth = 0): unknown {
  if (depth >= 4) {
    return value;
  }
  if (typeof value === 'string') {
    const text = value.trim();
    if (!text.startsWith('{') && !text.startsWith('[')) {
      return value;
    }
    try {
      return unwrapNestedJson(JSON.parse(text), depth + 1);
    } catch {
      return value;
    }
  }
  if (Array.isArray(value)) {
    // 全部为 { text } 文本块时展平为纯文本再继续解析
    const texts = value.map((item) =>
      item && typeof item === 'object' && 'text' in item
        ? (item as { text: unknown }).text
        : undefined,
    );
    if (texts.length > 0 && texts.every((item) => typeof item === 'string')) {
      return unwrapNestedJson(texts.join('\n'), depth + 1);
    }
    return value;
  }
  return value;
}

/**
 * 工具入参 / 返回的美化展示文本
 * @description 逐层解开嵌套 JSON 字符串后按 2 空格缩进输出；纯文本原样返回，便于直接阅读
 */
export function formatToolContent(value: unknown): string {
  const normalized = unwrapNestedJson(value);
  if (typeof normalized === 'string') {
    return normalized;
  }
  if (normalized === undefined || normalized === null) {
    return '';
  }
  try {
    return JSON.stringify(normalized, null, 2);
  } catch {
    return String(normalized);
  }
}

/**
 * 尝试按结构化信封解析 SSE 负载
 * @description 命中 role / msgs 结构时返回信封对象，否则返回 undefined（由上层回退为纯文本增量）
 */
export function parseChatPayload(raw: string): ChatStreamPayload | undefined {
  const text = raw?.trim() ?? '';
  if (!text.startsWith('{')) {
    return undefined;
  }
  try {
    const obj = JSON.parse(text) as Record<string, unknown>;
    if (!obj || typeof obj !== 'object' || Array.isArray(obj)) {
      return undefined;
    }
    const isEnvelope = Array.isArray(obj.msgs) || typeof obj.role === 'string';
    return isEnvelope ? (obj as ChatStreamPayload) : undefined;
  } catch {
    return undefined;
  }
}

/** SSE 流式回调 */
export interface ChatStreamHandlers {
  /** 收到增量文本片段（老协议纯文本：event: delta 且 data 非 JSON 信封） */
  onDelta?: (delta: string) => void;
  /** 收到结构化信封（新协议：data 为含 msgs 的 JSON 对象） */
  onPayload?: (payload: ChatStreamPayload) => void;
  /** 工具调用（event: tool_call） */
  onToolCall?: (event: ChatToolEvent) => void;
  /** 工具返回（event: tool_result） */
  onToolResult?: (event: ChatToolEvent) => void;
  /** 流正常结束（收到 done 事件或连接自然关闭） */
  onDone?: () => void;
  /** 出错：SSE error 事件或流式过程中的异常（主动中断不会触发） */
  onError?: (error: Error) => void;
}

const { apiURL } = useAppConfig(import.meta.env, import.meta.env.PROD);

/** 拼接接口地址（去掉 baseURL 末尾斜杠，避免出现 //） */
function resolveUrl(path: string) {
  const base = (apiURL ?? '').replace(/\/+$/, '');
  return `${base}${path}`;
}

/** 解析单个 SSE 事件块（field: value 行；data 多行以 \n 连接） */
function parseSseEvent(block: string): { data: string; event: string } {
  let event = 'message';
  const dataLines: string[] = [];
  for (const line of block.split('\n')) {
    // 空行/以 : 开头的注释行忽略
    if (!line || line.startsWith(':')) {
      continue;
    }
    const sep = line.indexOf(':');
    const field = sep === -1 ? line : line.slice(0, sep);
    let value = sep === -1 ? '' : line.slice(sep + 1);
    if (value.startsWith(' ')) {
      value = value.slice(1);
    }
    if (field === 'event') {
      event = value;
    } else if (field === 'data') {
      dataLines.push(value);
    }
  }
  return { data: dataLines.join('\n'), event };
}

/**
 * 发起流式对话（SSE）
 * @description 返回的 Promise 在流结束（resolve）或失败（reject）时兑现；
 * 中断请传入 AbortSignal，主动中断会被静默处理（不触发 onError，也不抛出）。
 * @param endpoint 调试接口前端路径（= 代理前缀 `/agent` + 后端真实路径）；
 *   智能体调试默认 `/agent/agent/chat/stream/debug`（后端 `/agent/chat/stream/debug`），
 *   凭证级调试传 `/agent/model/chat/stream/debug`（后端 `/model/chat/stream/debug`）。
 */
export async function streamChatDebugApi(
  params: ChatReq,
  handlers: ChatStreamHandlers = {},
  signal?: AbortSignal,
  endpoint = '/agent/agent/chat/stream/debug',
): Promise<void> {
  const token = useAccessStore().accessToken;

  let response: Response;
  try {
    response = await fetch(resolveUrl(endpoint), {
      body: JSON.stringify(params),
      headers: {
        Accept: 'text/event-stream',
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      method: 'POST',
      signal,
    });
  } catch (error) {
    // 主动中断视为正常结束
    if ((error as Error)?.name === 'AbortError') {
      return;
    }
    throw error;
  }

  // 非 2xx（如参数校验失败返回 JSON）时读取错误信息抛出
  if (!response.ok) {
    const text = await response.text().catch(() => '');
    throw new Error(text || `请求失败：HTTP ${response.status}`);
  }
  if (!response.body) {
    throw new Error('当前浏览器不支持流式响应');
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';
  let finished = false;

  /** 处理一个完整事件块：按事件类型分发；收到 done 后置 finished */
  function handleBlock(block: string) {
    if (finished) {
      return;
    }
    const { data, event } = parseSseEvent(block);
    if (event === 'done' || data === '[DONE]') {
      finished = true;
      return;
    }
    if (!data) {
      return;
    }
    switch (event) {
      case 'error': {
        handlers.onError?.(new Error(data));
        break;
      }
      case 'tool_call': {
        handlers.onToolCall?.(parseChatToolEvent(data));
        break;
      }
      case 'tool_result': {
        handlers.onToolResult?.(parseChatToolEvent(data));
        break;
      }
      // delta 及无事件名（默认 message）：优先按结构化信封分发，否则按纯文本增量追加
      case 'delta':
      case 'message':
      default: {
        const payload = parseChatPayload(data);
        if (payload) {
          handlers.onPayload?.(payload);
        } else {
          handlers.onDelta?.(data);
        }
      }
    }
  }

  try {
    while (!finished) {
      const { done, value } = await reader.read();
      if (done) {
        break;
      }
      buffer += decoder
        .decode(value, { stream: true })
        .replaceAll('\r\n', '\n');
      let index = buffer.indexOf('\n\n');
      while (index !== -1 && !finished) {
        handleBlock(buffer.slice(0, index));
        buffer = buffer.slice(index + 2);
        index = buffer.indexOf('\n\n');
      }
    }
    // 处理最后一个未以空行结尾的事件块
    if (!finished && buffer.trim()) {
      handleBlock(buffer);
    }
    handlers.onDone?.();
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') {
      handlers.onDone?.();
      return;
    }
    handlers.onError?.(error as Error);
    throw error;
  } finally {
    // 结束或中断后主动释放连接
    void reader.cancel().catch(() => {});
  }
}
