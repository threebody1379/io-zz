<script setup lang="ts">
import type {
  AgentUserMsgDTO,
  AgentUserSessionDTO,
  AgentUserSessionPageQuery,
  ChatStreamMsg,
  ChatStreamPayload,
} from '#/api';
import type { ChatMessage } from '#/views/agent/components/useAgentChat';

import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';

import {
  Button,
  Empty,
  Pagination,
  Space,
  Spin,
  Textarea,
} from 'ant-design-vue';

import {
  getAgentUserSessionDetailApi,
  getAgentUserSessionPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import AgentChatMessages from '#/views/agent/components/AgentChatMessages.vue';
import {
  appendChatPayload,
  useAgentChat,
} from '#/views/agent/components/useAgentChat';

/**
 * 历史会话（会话回看 + 续聊）
 * @description 对接 agent-server 用户会话：
 * - 左侧：`/agent-user-session/page`（needAgent=true）分页拉取会话，展示标题 / 智能体 / 创建时间
 * - 右侧：点击会话调 `/agent-user-session/detail`（needMsg=true）取消息，按角色渲染对话框；
 *   消息结构与流式信封同构，复用 appendChatPayload 渲染，非最终输出（outputKey !== finalOutputKey）
 *   的环节折叠为「中间过程」，用户默认只看到最终输出
 * - 续聊：复用智能体对话 SSE（前端 `/agent/agent/chat/stream/debug`），
 *   请求体传 { threadId（该会话线程）, message, agentCode（该会话智能体编码） }，
 *   即可在同一线程继续追加消息（新消息由后端落库到该会话）
 */

/** 通用（graph）智能体对话接口前端路径（代理前缀 /agent + 后端 /agent/chat/stream/debug） */
const AGENT_CHAT_ENDPOINT = '/agent/agent/chat/stream/debug';
/**
 * Harness 智能体对话接口前端路径（代理前缀 /agent + 后端 /harness/chat/stream/debug）
 * @description 历史会话的 agent.type 为 HARNESS 时切到独立端点，SSE 负载结构一致，复用同一套解析。
 */
const HARNESS_CHAT_ENDPOINT = '/agent/harness/chat/stream/debug';

/** 按当前会话智能体类型选择续聊端点 */
const chatEndpoint = computed(() =>
  current.value?.agent?.type === 'HARNESS'
    ? HARNESS_CHAT_ENDPOINT
    : AGENT_CHAT_ENDPOINT,
);

/* ----------------------------- 左侧：会话分页 ----------------------------- */
const listLoading = ref(false);
const sessions = ref<AgentUserSessionDTO[]>([]);
const total = ref(0);
const pager = reactive({ current: 1, pageSize: 10 });

/** 会话标题（空标题兜底） */
function sessionTitle(session?: AgentUserSessionDTO) {
  return session?.title || '未命名会话';
}

/** 智能体名称：needAgent 装配 agent 时取名称，缺失回落编码 / ID */
function agentName(session?: AgentUserSessionDTO) {
  if (!session) {
    return '-';
  }
  return (
    session.agent?.name ??
    session.agent?.code ??
    (session.agentId === undefined ? '-' : `#${session.agentId}`)
  );
}

async function loadSessions() {
  listLoading.value = true;
  try {
    const params: AgentUserSessionPageQuery = {
      needAgent: true,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    const data = await getAgentUserSessionPageApi(params);
    sessions.value = data.records ?? [];
    total.value = data.total ?? 0;
  } catch {
    sessions.value = [];
    total.value = 0;
  } finally {
    listLoading.value = false;
  }
}

function handlePageChange(current: number, pageSize: number) {
  pager.current = current;
  pager.pageSize = pageSize;
  loadSessions();
}

/* ----------------------------- 右侧：详情与续聊 ----------------------------- */
const detailLoading = ref(false);
const current = ref<AgentUserSessionDTO>();
const inputText = ref('');
const scrollRef = ref<HTMLDivElement>();

const { messages, send, sending, stop, threadId } = useAgentChat();

/**
 * 历史消息 DTO → 结构化信封
 * @description 新结构与流式信封同构（agentCode / agentType / outputKey / finalOutputKey + msgs），
 * 直接搬运即可复用流式那套渲染规则；旧结构（content）按等价的 msgs 片段兼容，老会话仍可正常渲染
 */
function toPayload(msg: AgentUserMsgDTO): ChatStreamPayload {
  return {
    agent: {
      agentCode: msg.agentCode,
      finalOutputKey: msg.finalOutputKey ?? undefined,
      outputKey: msg.outputKey ?? undefined,
      type: msg.agentType,
    },
    role: msg.role,
    threadId: msg.threadId,
    msgs: msg.msgs?.length ? msg.msgs : legacyMsgs(msg),
  };
}

/** 旧结构（content）→ 新片段：TOOL 行按工具返回展示，其余按文本 */
function legacyMsgs(msg: AgentUserMsgDTO): ChatStreamMsg[] {
  if (!msg.content) {
    return [];
  }
  const isTool = (msg.role ?? '').toUpperCase() === 'TOOL';
  return [
    {
      content: isTool ? { result: msg.content } : { message: msg.content },
      mimeType: 'text/plain',
      type: isTool ? 'tool_result' : 'delta',
    },
  ];
}

/** 附件（parts）追加为文件块 */
function appendParts(message: ChatMessage, msg: AgentUserMsgDTO) {
  for (const part of msg.parts ?? []) {
    message.blocks.push({ kind: 'file', part });
  }
}

/** 知识库引用（ragReferences）追加为引用块：缺失（如旧数据 / 未命中）时不建块 */
function appendReferences(message: ChatMessage, msg: AgentUserMsgDTO) {
  const references = msg.ragReferences ?? [];
  if (references.length) {
    message.blocks.push({ kind: 'reference', references });
  }
}

/**
 * 历史消息列表 → 对话消息列表
 * @description 用户消息独立成条；同一轮的连续助手消息（如 SEQUENTIAL 的 RA1 / RA2 两个环节）
 * 合并进同一个助手气泡，其中非最终输出（outputKey !== finalOutputKey）的环节自动折叠为
 * 「中间过程」，用户默认只看到最终输出，与实时对话保持一致
 */
function toChatMessages(list: AgentUserMsgDTO[]): ChatMessage[] {
  const result: ChatMessage[] = [];
  for (const dto of list) {
    const isUser = (dto.role ?? '').toUpperCase() === 'USER';
    const last = result[result.length - 1];
    if (!isUser && last && last.role === 'assistant') {
      appendChatPayload(last, toPayload(dto));
      appendParts(last, dto);
      appendReferences(last, dto);
      continue;
    }
    const message: ChatMessage = {
      blocks: [],
      id: result.length + 1,
      role: isUser ? 'user' : 'assistant',
      status: 'done',
    };
    appendChatPayload(message, toPayload(dto));
    appendParts(message, dto);
    appendReferences(message, dto);
    result.push(message);
  }
  return result;
}

/** 滚动到消息区底部 */
async function scrollToBottom() {
  await nextTick();
  const el = scrollRef.value;
  if (el) {
    el.scrollTop = el.scrollHeight;
  }
}

watch(messages, () => scrollToBottom(), { deep: true });

/** 选中会话：拉详情（含消息）并回放，同时把对话线程切到该会话 */
async function selectSession(session: AgentUserSessionDTO) {
  if (session.id === undefined) {
    return;
  }
  stop();
  current.value = session;
  detailLoading.value = true;
  try {
    const detail = await getAgentUserSessionDetailApi({
      id: session.id,
      needMsg: true,
    });
    // 详情只装配消息（needMsg），智能体信息沿用列表行（needAgent）已装配的，
    // 供标题展示与续聊 agentCode 使用
    current.value = {
      ...session,
      ...detail,
      agent: detail.agent ?? session.agent,
    };
    messages.value = toChatMessages(detail.msgs ?? []);
    // 续聊沿用原会话线程：请求体 threadId 取该会话的 threadId（缺失时退回会话 ID）
    threadId.value = detail.threadId ?? String(detail.id ?? session.id);
    await scrollToBottom();
  } catch {
    messages.value = [];
  } finally {
    detailLoading.value = false;
  }
}

/** 继续对话：在同一 threadId 上追加消息 */
async function handleSend() {
  const text = inputText.value;
  if (!text.trim() || !current.value) {
    return;
  }
  inputText.value = '';
  await send(
    { agentCode: current.value.agent?.code },
    text,
    chatEndpoint.value,
  );
}

/** Enter 发送，Shift + Enter 换行 */
function handleEnter(event: KeyboardEvent) {
  if (event.shiftKey) {
    return;
  }
  event.preventDefault();
  handleSend();
}

onMounted(async () => {
  await loadSessions();
  // 默认选中首个会话，直接展示对话内容
  const first = sessions.value[0];
  if (first) {
    await selectSession(first);
  }
});
</script>

<template>
  <div class="flex h-[calc(100vh-180px)] gap-4">
    <!-- 左侧：会话列表 -->
    <div class="flex w-80 shrink-0 flex-col rounded-md border border-border">
      <div
        class="flex items-center justify-between border-b border-border px-3 py-2"
      >
        <span class="text-sm text-muted-foreground">共 {{ total }} 个会话</span>
        <Button size="small" @click="loadSessions">刷新</Button>
      </div>

      <div class="min-h-0 flex-1 overflow-y-auto p-2">
        <Spin :spinning="listLoading">
          <div
            v-if="!sessions.length"
            class="pt-10 text-center text-sm text-muted-foreground"
          >
            暂无会话
          </div>
          <div
            v-for="session in sessions"
            :key="session.id"
            class="mb-1 cursor-pointer rounded-md border px-3 py-2 transition-colors"
            :class="
              session.id === current?.id
                ? 'border-primary bg-primary/5'
                : 'border-transparent hover:bg-accent'
            "
            @click="selectSession(session)"
          >
            <div
              class="truncate text-sm font-medium"
              :title="sessionTitle(session)"
            >
              {{ sessionTitle(session) }}
            </div>
            <div
              class="mt-1 flex items-center justify-between gap-2 text-xs text-muted-foreground"
            >
              <span class="truncate" :title="agentName(session)">
                {{ agentName(session) }}
              </span>
              <span class="shrink-0">
                {{ formatDateTime(session.createTime) }}
              </span>
            </div>
          </div>
        </Spin>
      </div>

      <div class="border-t border-border px-3 py-2">
        <Pagination
          size="small"
          :current="pager.current"
          :page-size="pager.pageSize"
          :total="total"
          @change="handlePageChange"
        />
      </div>
    </div>

    <!-- 右侧：对话回放与续聊 -->
    <div class="flex min-w-0 flex-1 flex-col gap-3">
      <template v-if="current">
        <div class="flex items-center gap-2">
          <span class="truncate text-sm font-semibold">
            {{ sessionTitle(current) }}
          </span>
          <span class="shrink-0 text-xs text-muted-foreground">
            智能体：{{ agentName(current) }}
          </span>
        </div>

        <div
          ref="scrollRef"
          class="min-h-0 flex-1 overflow-y-auto rounded-md border border-border p-4"
        >
          <Spin :spinning="detailLoading">
            <AgentChatMessages :messages="messages" />
          </Spin>
        </div>

        <div class="flex items-end gap-2">
          <Textarea
            v-model:value="inputText"
            :auto-size="{ minRows: 2, maxRows: 6 }"
            class="flex-1"
            :disabled="sending"
            placeholder="继续对话，Enter 发送，Shift + Enter 换行"
            @press-enter="handleEnter"
          />
          <Space direction="vertical">
            <Button v-if="sending" danger @click="stop">停止</Button>
            <Button v-else type="primary" @click="handleSend">发送</Button>
          </Space>
        </div>
      </template>

      <Empty v-else class="mt-20" description="请选择左侧会话" />
    </div>
  </div>
</template>
