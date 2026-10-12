<script setup lang="ts">
import { computed } from 'vue';

import SequentialPipeline from './components/SequentialPipeline.vue';

/**
 * 顺序执行（SEQUENTIAL）类型配置详情：SequentialConfig
 * @description 以图标链路展示子智能体的执行次序（开始 → 步骤… → 输出结果），
 * 并在顶部标注上游结果传递方式（passResultMode）与输出节点（outputLast），
 * INSTRUCTION 模式额外展示注入模板。
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const subAgentCodes = computed<string[]>(() => {
  const cfg = (props.config ?? {}) as Record<string, unknown>;
  return Array.isArray(cfg.subAgentCodes)
    ? (cfg.subAgentCodes as string[])
    : [];
});

const passResultMode = computed<string>(() => {
  const cfg = (props.config ?? {}) as Record<string, unknown>;
  return (cfg.passResultMode as string) ?? '';
});

const passResultTemplate = computed<string>(() => {
  const cfg = (props.config ?? {}) as Record<string, unknown>;
  return (cfg.passResultTemplate as string) ?? '';
});

/** 是否以末位子智能体作为输出（后端默认 false/null，即输出节点不明确） */
const outputLast = computed<boolean>(() => {
  const cfg = (props.config ?? {}) as Record<string, unknown>;
  return cfg.outputLast === true;
});
</script>

<template>
  <SequentialPipeline
    :codes="subAgentCodes"
    :pass-mode="passResultMode"
    :pass-template="passResultTemplate"
    :output-last="outputLast"
    title="子智能体（顺序执行）"
  />
</template>
