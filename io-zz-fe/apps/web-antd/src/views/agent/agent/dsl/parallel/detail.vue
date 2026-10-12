<script setup lang="ts">
import { computed } from 'vue';

import ParallelPipeline from './components/ParallelPipeline.vue';

/**
 * 并行执行（PARALLEL）类型配置详情：ParallelConfig
 * @description 以流程图展示「并行分发 → N 路分支同时执行 → 结果合并 → 输出结果」，
 * 配置了合并智能体时链路尾部追加该节点；下方补充合并策略、并发数等字段明细。
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

const subAgentCodes = computed<string[]>(() =>
  Array.isArray(cfg.value.subAgentCodes)
    ? (cfg.value.subAgentCodes as string[])
    : [],
);

const mergeStrategy = computed<string>(
  () => (cfg.value.mergeStrategy as string) ?? '',
);

const mergeAgentCode = computed<string>(
  () => (cfg.value.mergeAgentCode as string) ?? '',
);

const maxConcurrency = computed<number | undefined>(() => {
  const value = cfg.value.maxConcurrency;
  return value === undefined || value === null ? undefined : Number(value);
});

/** 合并策略 → 文案（附后端枚举名） */
const MERGE_STRATEGY_LABEL: Record<string, string> = {
  CONCATENATION: '文本拼接（CONCATENATION）',
  DEFAULT: '默认合并（DEFAULT）',
  LIST: '列表合并（LIST）',
};

/** 分隔符展示：换行转义为 \n，未配置时提示默认值 */
const separatorText = computed(() => {
  const value = cfg.value.separator;
  if (typeof value !== 'string' || value === '') {
    return '默认（换行）';
  }
  return value.replaceAll('\n', String.raw`\n`);
});

const fields = computed(() => [
  {
    label: '合并策略',
    value:
      MERGE_STRATEGY_LABEL[mergeStrategy.value] ?? mergeStrategy.value ?? '-',
  },
  { label: '拼接分隔符', value: separatorText.value },
  {
    label: '最大并发数',
    value: maxConcurrency.value ?? '不限制',
  },
  {
    label: '合并智能体',
    value: mergeAgentCode.value || '无（直接输出并行结果）',
  },
]);
</script>

<template>
  <div class="space-y-3">
    <ParallelPipeline
      :codes="subAgentCodes"
      :max-concurrency="maxConcurrency"
      :merge-agent-code="mergeAgentCode"
      :merge-strategy="mergeStrategy"
      title="子智能体（并行执行）"
    />

    <div class="grid grid-cols-2 gap-x-6 gap-y-4 rounded-md bg-muted/50 p-3">
      <div v-for="f in fields" :key="f.label">
        <div class="text-xs text-muted-foreground">{{ f.label }}</div>
        <div class="mt-1 break-all text-sm">{{ f.value }}</div>
      </div>
    </div>
  </div>
</template>
