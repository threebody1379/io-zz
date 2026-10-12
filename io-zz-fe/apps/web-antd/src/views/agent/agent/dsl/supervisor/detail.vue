<script setup lang="ts">
import { computed, onMounted } from 'vue';

import { useAgentList } from '../composables/useAgentList';
import SupervisorPipeline from './components/SupervisorPipeline.vue';

/**
 * Supervisor 多智能体（SUPERVISOR）类型配置详情：SupervisorConfig
 * @description 以流程图展示「用户任务 → 主管智能体决策 → 分派子智能体 → 结果回传 → FINISH」的循环链路
 * （主管智能体由框架用当前智能体自动构建），列表下方补充模型相关字段；
 * 子智能体的 capability 覆盖其自身 description，单独展示原文。
 */

interface SupervisorSubAgentSource {
  capability?: string;
  code: string;
}

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const { load, nameOf } = useAgentList();

onMounted(load);

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

/** 子智能体（优先 subAgents，未配置回退 subAgentCodes） */
const subAgents = computed<SupervisorSubAgentSource[]>(() => {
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

const fields = computed(() => [
  { label: '凭证', value: (cfg.value.credentialCode as string) || '-' },
  { label: '模型', value: (cfg.value.modelCode as string) || '-' },
  { label: '采样温度', value: cfg.value.temperature ?? '-' },
  { label: 'topP', value: cfg.value.topP ?? '-' },
]);
</script>

<template>
  <div class="space-y-3">
    <SupervisorPipeline
      :sub-agents="subAgents"
      title="主管调度流程（Supervisor）"
    />

    <div class="grid grid-cols-2 gap-x-6 gap-y-4">
      <div v-for="f in fields" :key="f.label">
        <div class="text-xs text-muted-foreground">{{ f.label }}</div>
        <div class="mt-1 break-all text-sm">{{ f.value }}</div>
      </div>
      <div class="col-span-2">
        <div class="text-xs text-muted-foreground">子智能体</div>
        <div class="mt-1 flex flex-wrap gap-1">
          <span
            v-for="item in subAgents"
            :key="item.code"
            class="rounded bg-muted px-2 py-0.5 text-xs"
          >
            {{ nameOf(item.code) }}
          </span>
          <span v-if="!subAgents.length" class="text-sm">-</span>
        </div>
      </div>
    </div>

    <div>
      <div class="text-xs text-muted-foreground">系统提示词</div>
      <pre
        class="mt-1 max-h-60 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ (cfg.systemPrompt as string) || '-' }}</pre
      >
    </div>
  </div>
</template>
