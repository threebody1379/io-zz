<script setup lang="ts">
import type { ProviderModelDTO } from '#/api';

import { computed, nextTick, onMounted, ref, watch } from 'vue';

import { Alert, Button, Form, Input, Select, Space, Textarea } from 'ant-design-vue';

import { getProviderModelListApi } from '#/api';
import AgentChatMessages from '#/views/agent/components/AgentChatMessages.vue';
import { useAgentChat } from '#/views/agent/components/useAgentChat';

/**
 * 凭证对话调试（固定凭证，模型用户自选）
 * @description 对接 agent-server `/model/chat/stream/debug`（SSE 流式）：
 * - 凭证由调用方固定传入，不支持切换；模型可下拉自选（默认取首个可用 Chat 模型）
 * - SSE 事件：delta 文本 / tool_call 工具调用 / tool_result 工具返回 / error 错误 / done 结束
 */
const props = defineProps<{
  /** 固定凭证编码（必填，作为 ChatReq.credentialCode 传给后端） */
  credentialCode: string;
  /** 固定凭证 ID（对应 CredentialDTO.id，用于加载其模型列表） */
  credentialId?: number;
  /** 预选模型编码（默认取首个可用模型） */
  modelCode?: string;
  /** 预填系统提示词（留空使用后端默认提示词） */
  systemPrompt?: string;
  /** 凭证名称（顶部提示与只读展示） */
  title?: string;
}>();

/** 凭证对话接口前端路径（代理前缀 /agent + 后端 /model/chat/stream/debug） */
const CREDENTIAL_CHAT_ENDPOINT = '/agent/model/chat/stream/debug';

const { clear, messages, send, sending, stop } = useAgentChat();

/** 只读展示的凭证文案（名称优先，回落编码） */
const credentialDisplay = computed(() => props.title || props.credentialCode);

const modelLoading = ref(false);
const credentialModels = ref<ProviderModelDTO[]>([]);
const selectedModelCode = ref<string>();
const selectedSystemPrompt = ref('');

const inputText = ref('');
const scrollRef = ref<HTMLDivElement>();

/** 模型下拉选项：优先对话类型与启用状态，兜底展示全部可用模型 */
const modelOptions = computed(() => {
  const list = credentialModels.value;
  const chatModels = list.filter((item) => item.type === 'CHAT');
  const typed = chatModels.length > 0 ? chatModels : list;
  const enabled = typed.filter((item) => item.status === 'ENABLE');
  const base = enabled.length > 0 ? enabled : typed;
  return base.flatMap((item) => {
    if (!item.code) {
      return [];
    }
    return [
      {
        label: item.name ? `${item.name}（${item.code}）` : item.code,
        value: item.code,
      },
    ];
  });
});

/** 加载凭证下的模型（失败不阻塞对话） */
async function loadModels(pid?: number, preferModelCode?: string) {
  selectedModelCode.value = undefined;
  credentialModels.value = [];
  if (pid === undefined) {
    return;
  }
  modelLoading.value = true;
  try {
    credentialModels.value = await getProviderModelListApi({ credentialId: pid });
    const preferred = preferModelCode
      ? modelOptions.value.find((item) => item.value === preferModelCode)
      : undefined;
    const first = preferred ?? modelOptions.value[0];
    if (first) {
      selectedModelCode.value = first.value;
    }
  } catch {
    credentialModels.value = [];
  } finally {
    modelLoading.value = false;
  }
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

async function handleSend() {
  if (!props.credentialCode) {
    return;
  }
  const text = inputText.value;
  if (!text.trim()) {
    return;
  }
  inputText.value = '';
  await send(
    {
      credentialCode: props.credentialCode,
      ...(selectedModelCode.value
        ? { modelCode: selectedModelCode.value }
        : {}),
      ...(selectedSystemPrompt.value.trim()
        ? { systemPrompt: selectedSystemPrompt.value.trim() }
        : {}),
    },
    text,
    CREDENTIAL_CHAT_ENDPOINT,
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

/** 初始化：固定凭证，加载其模型并预填提示词 */
function init() {
  clear();
  selectedSystemPrompt.value = props.systemPrompt ?? '';
  loadModels(props.credentialId, props.modelCode);
}

onMounted(init);
</script>

<template>
  <div class="flex h-[calc(100vh-200px)] flex-col gap-3">
    <Alert v-if="title" :message="`正在调试：${title}`" show-icon type="info" />

    <!-- 配置区（凭证固定只读，模型用户自选） -->
    <!--
      宽度定在包裹 div 上：antd 组件样式为无层样式（优先级高于 Tailwind 的 utilities 层），
      直接把 w-* 写在 Input/Select 上会被其 width:100% 覆盖；而 inline 表单的控件是
      “内容自适应”宽度，会导致可搜索的 Select 在输入字符（已选项不渲染）后塌缩变窄。
    -->
    <Form class="flex flex-wrap gap-3" layout="inline">
      <Form.Item label="凭证">
        <div class="w-64">
          <Input :value="credentialDisplay" disabled />
        </div>
      </Form.Item>
      <Form.Item label="模型">
        <div class="w-64">
          <Select
            v-model:value="selectedModelCode"
            allow-clear
            :loading="modelLoading"
            option-filter-prop="label"
            :options="modelOptions"
            placeholder="请选择模型"
            show-search
          />
        </div>
      </Form.Item>
      <Form.Item label="系统提示词">
        <div class="w-72">
          <Input
            v-model:value="selectedSystemPrompt"
            allow-clear
            placeholder="留空使用后端默认提示词"
          />
        </div>
      </Form.Item>
      <Form.Item>
        <Button :disabled="sending" @click="clear">清空对话</Button>
      </Form.Item>
    </Form>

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
