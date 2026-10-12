<script setup lang="ts">
import { computed, onMounted } from 'vue';

import { useAgentList } from '../composables/useAgentList';
import LlmRoutingPipeline from './components/LlmRoutingPipeline.vue';

/**
 * LLM 路由（LLM_ROUTING）类型配置详情：LlmRoutingConfig
 * @description 以流程图展示「用户请求 → LLM 路由判断 → 候选子智能体（含路由能力描述）→ 兜底」，
 * 列表下方补充模型相关字段；instruction / systemPrompt 为路由提示词，单独展示原文。
 */

interface RoutingSubAgentSource {
  capability?: string;
  code: string;
}

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const { load, nameOf } = useAgentList();

onMounted(load);

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

/** 候选子智能体（优先 subAgents，未配置回退 subAgentCodes） */
const subAgents = computed<RoutingSubAgentSource[]>(() => {
  const rawSubs = Array.isArray(cfg.value.subAgents)
    ? cfg.value.subAgents
    : null;
  if (rawSubs && rawSubs.length > 0) {
    return rawSubs.map((item: Record<string, unknown>) => ({
      capability: (item.capability as string) ?? '',
      code: (item.code as string) ?? '',
    }));
  }
  return Array.isArray(cfg.value.subAgentCodes)
    ? (cfg.value.subAgentCodes as string[]).map((code) => ({
        capability: '',
        code,
      }))
    : [];
});

const fallbackAgent = computed<string>(
  () => (cfg.value.fallbackAgent as string) ?? '',
);

const instruction = computed<string>(
  () => (cfg.value.instruction as string) ?? '',
);

const fields = computed(() => [
  { label: '凭证', value: (cfg.value.credentialCode as string) || '-' },
  { label: '模型', value: (cfg.value.modelCode as string) || '-' },
  { label: '采样温度', value: cfg.value.temperature ?? '-' },
  { label: 'topP', value: cfg.value.topP ?? '-' },
  { label: '兜底智能体', value: nameOf(fallbackAgent.value) },
]);
</script>

<template>
  <div class="space-y-3">
    <LlmRoutingPipeline
      :fallback-agent="fallbackAgent"
      :instruction="instruction"
      :sub-agents="subAgents"
      title="候选子智能体（LLM 路由）"
    />

    <div class="grid grid-cols-2 gap-x-6 gap-y-4 rounded-md bg-muted/50 p-3">
      <div v-for="f in fields" :key="f.label">
        <div class="text-xs text-muted-foreground">{{ f.label }}</div>
        <div class="mt-1 break-all text-sm">{{ f.value }}</div>
      </div>
    </div>

    <div class="col-span-2">
      <div class="text-xs text-muted-foreground">路由指令</div>
      <pre
        class="mt-1 max-h-60 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ instruction || '-' }}</pre>
    </div>

    <div class="col-span-2">
      <div class="text-xs text-muted-foreground">系统提示词</div>
      <pre
        class="mt-1 max-h-60 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ (cfg.systemPrompt as string) || '-' }}</pre>
    </div>
  </div>
</template>
