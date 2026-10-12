<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue';

import { Alert, Button, Space, Textarea } from 'ant-design-vue';

import type { AgentDslType } from '#/api';

import AgentChatMessages from '#/views/agent/components/AgentChatMessages.vue';
import { useAgentChat } from '#/views/agent/components/useAgentChat';

/**
 * 智能体对话调试
 * @description 对接 agent-server 智能体对话接口（前端路径 `/agent/agent/chat/stream/debug`
 *   → 代理剥掉 `/api/agent` 后为后端 `/agent/chat/stream/debug`，SSE 流式）：
 * - 使用智能体自身配置的凭证与模型，无需（也不允许）用户选择模型/凭证
 * - SSE 事件：delta 文本 / tool_call 工具调用 / tool_result 工具返回 / error 错误 / done 结束；
 *   delta 的 data 为结构化信封（role / threadId / agent / msgs），由 useAgentChat 解析并按来源展示
 */
const props = defineProps<{
  /** 智能体编码（后端据此加载凭证与模型） */
  agentCode: string;
  /** 智能体名称（顶部提示） */
  title?: string;
  /** 智能体类型：HARNESS 走独立的对话接口，其余走通用 graph 接口 */
  agentType?: AgentDslType;
}>();

/** 通用（graph）智能体对话接口前端路径（代理前缀 /agent + 后端 /agent/chat/stream/debug） */
const AGENT_CHAT_ENDPOINT = '/agent/agent/chat/stream/debug';
/**
 * Harness 智能体对话接口前端路径（代理前缀 /agent + 后端 /harness/chat/stream/debug）
 * @description 后端 harness 侧独立实现 {@code HarnessChatController}，与 graph 侧
 *   {@code AgentChatController} 路径不同，但 SSE 负载结构（AgentMessage）一致，
 *   故复用同一套 useAgentChat 解析与渲染逻辑，仅切换端点。
 */
const HARNESS_CHAT_ENDPOINT = '/agent/harness/chat/stream/debug';

/** 按类型选择对话端点 */
const chatEndpoint = computed(() =>
  props.agentType === 'HARNESS' ? HARNESS_CHAT_ENDPOINT : AGENT_CHAT_ENDPOINT,
);

const { clear, messages, send, sending, stop } = useAgentChat();
const inputText = ref('');
const scrollRef = ref<HTMLDivElement>();

/** 滚动到消息区底部 */
async function scrollToBottom() {
  await nextTick();
  const el = scrollRef.value;
  if (el) {
    el.scrollTop = el.scrollHeight;
  }
}

watch(messages, () => scrollToBottom(), { deep: true });

async function handleSend() {
  if (!props.agentCode) {
    return;
  }
  const text = inputText.value;
  if (!text.trim()) {
    return;
  }
  inputText.value = '';
  await send({ agentCode: props.agentCode }, text, chatEndpoint.value);
}

/** Enter 发送，Shift + Enter 换行 */
function handleEnter(event: KeyboardEvent) {
  if (event.shiftKey) {
    return;
  }
  event.preventDefault();
  handleSend();
}

onMounted(clear);
</script>

<template>
  <div class="flex h-[calc(100vh-200px)] flex-col gap-3">
    <Alert
      v-if="title"
      :message="`正在调试智能体：${title}`"
      show-icon
      type="info"
    />

    <div class="flex justify-end">
      <Button :disabled="sending" @click="clear">清空对话</Button>
    </div>

    <!-- 消息区 -->
    <div
      ref="scrollRef"
      class="min-h-0 flex-1 overflow-y-auto rounded-md border border-border p-4"
    >
      <AgentChatMessages :messages="messages" />
    </div>

    <!-- 输入区 -->
    <div class="flex items-end gap-2">
      <Textarea
        v-model:value="inputText"
        :auto-size="{ minRows: 2, maxRows: 6 }"
        class="flex-1"
        :disabled="sending"
        placeholder="输入问题，Enter 发送，Shift + Enter 换行"
        @press-enter="handleEnter"
      />
      <Space direction="vertical">
        <Button v-if="sending" danger @click="stop">停止</Button>
        <Button v-else type="primary" @click="handleSend">发送</Button>
      </Space>
    </div>
  </div>
</template>
