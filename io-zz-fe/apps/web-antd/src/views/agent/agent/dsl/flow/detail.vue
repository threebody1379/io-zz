<script setup lang="ts">
import { computed, onMounted } from 'vue';

import { useAgentList } from '../composables/useAgentList';
import FlowPipeline from './components/FlowPipeline.vue';

/**
 * 工作流（FLOW）类型配置详情：FlowConfig
 * @description 以流程图展示「用户请求 → 按序匹配分支（命中即路由）→ 目标智能体」的路由链
 * （含嵌套子分支与默认分支），下方补充默认智能体、路由指令与模型相关字段。
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const { load, nameOf } = useAgentList();

onMounted(load);

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

const defaultAgentCode = computed(
  () => (cfg.value.defaultAgentCode as string) || '',
);

const branches = computed(() => cfg.value.branches);

const instruction = computed(() => (cfg.value.instruction as string) || '');

const fields = computed(() => [
  {
    label: '默认智能体',
    value: defaultAgentCode.value ? nameOf(defaultAgentCode.value) : '-',
  },
  { label: '凭证', value: (cfg.value.credentialCode as string) || '-' },
  { label: '模型', value: (cfg.value.modelCode as string) || '-' },
]);
</script>

<template>
  <div class="space-y-3">
    <FlowPipeline
      :branches="branches"
      :default-agent-code="defaultAgentCode"
      :instruction="instruction"
      title="条件分支路由（Flow）"
    />

    <div class="grid grid-cols-2 gap-x-6 gap-y-4">
      <div v-for="f in fields" :key="f.label">
        <div class="text-xs text-muted-foreground">{{ f.label }}</div>
        <div class="mt-1 break-all text-sm">{{ f.value }}</div>
      </div>
    </div>
  </div>
</template>
