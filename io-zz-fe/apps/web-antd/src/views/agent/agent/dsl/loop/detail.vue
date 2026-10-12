<script setup lang="ts">
import { computed, onMounted } from 'vue';

import { useAgentList } from '../composables/useAgentList';

/**
 * 循环（LOOP）类型配置详情：LoopConfig
 */

const MODE_LABELS: Record<string, string> = {
  COUNT: '计数(COUNT)',
  ARRAY: '数组(ARRAY)',
  CONDITION: '条件(CONDITION)',
};
const MESSAGE_SOURCE_LABELS: Record<string, string> = {
  LAST: '最后一条消息',
  LAST_USER: '最后一条用户消息',
  FIRST: '第一条消息',
};
const MATCH_LABELS: Record<string, string> = {
  CONTAINS: '包含',
  EQUALS: '相等',
  STARTS_WITH: '以指定内容开头',
  ENDS_WITH: '以指定内容结尾',
  REGEX: '正则匹配',
};

const props = defineProps<{
  config?: null | Record<string, unknown>;
}>();

const { load, nameOf } = useAgentList();

onMounted(load);

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);
const arrayCfg = computed(
  () => (cfg.value.array ?? {}) as Record<string, unknown>,
);
const conditionCfg = computed(
  () => (cfg.value.condition ?? {}) as Record<string, unknown>,
);

const mode = computed(() => (cfg.value.mode as string) || '');
const modeLabel = computed(
  () => MODE_LABELS[mode.value] ?? (mode.value || '-'),
);

/** ARRAY 模式 maxCount 忽略 */
const showMaxCount = computed(() => mode.value !== 'ARRAY');
const maxCountText = computed(() => {
  if (cfg.value.maxCount !== undefined && cfg.value.maxCount !== null) {
    return cfg.value.maxCount;
  }
  return mode.value === 'CONDITION' ? '默认 1000' : '-';
});

const arraySourceLabel = computed(
  () =>
    MESSAGE_SOURCE_LABELS[arrayCfg.value.source as string] ??
    '最后一条消息（默认）',
);
const arrayPathText = computed(
  () =>
    (arrayCfg.value.path as string) || '文本本身即 JSON 数组（默认）',
);

const conditionSourceLabel = computed(
  () =>
    MESSAGE_SOURCE_LABELS[conditionCfg.value.source as string] ??
    '最后一条消息（默认）',
);
const conditionMatchLabel = computed(
  () =>
    MATCH_LABELS[conditionCfg.value.match as string] ?? '包含（默认）',
);
const conditionValueText = computed(
  () => (conditionCfg.value.value as string) || '-',
);
const conditionNegateText = computed(() =>
  conditionCfg.value.negate === true ? '是' : '否',
);
</script>

<template>
  <div class="grid grid-cols-2 gap-x-6 gap-y-4">
    <div>
      <div class="text-xs text-muted-foreground">循环智能体</div>
      <div class="mt-1 break-all text-sm">
        {{ nameOf(cfg.subAgentCode as string) }}
      </div>
    </div>
    <div>
      <div class="text-xs text-muted-foreground">循环模式</div>
      <div class="mt-1 break-all text-sm">{{ modeLabel }}</div>
    </div>
    <div v-if="showMaxCount">
      <div class="text-xs text-muted-foreground">最大循环次数</div>
      <div class="mt-1 break-all text-sm">{{ maxCountText }}</div>
    </div>

    <!-- ARRAY：数组提取配置 -->
    <template v-if="mode === 'ARRAY'">
      <div>
        <div class="text-xs text-muted-foreground">数组来源</div>
        <div class="mt-1 break-all text-sm">{{ arraySourceLabel }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">字段路径</div>
        <div class="mt-1 break-all text-sm">{{ arrayPathText }}</div>
      </div>
    </template>

    <!-- CONDITION：终止条件 -->
    <div v-if="mode === 'CONDITION'" class="col-span-2">
      <div class="mb-2 text-xs text-muted-foreground">终止条件</div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4 rounded-md bg-muted/50 p-3">
        <div>
          <div class="text-xs text-muted-foreground">消息来源</div>
          <div class="mt-1 break-all text-sm">{{ conditionSourceLabel }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">匹配方式</div>
          <div class="mt-1 break-all text-sm">{{ conditionMatchLabel }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">匹配内容</div>
          <pre
            class="mt-1 max-h-40 overflow-auto rounded-md bg-muted p-2 text-xs leading-relaxed"
>{{ conditionValueText }}</pre
          >
        </div>
        <div>
          <div class="text-xs text-muted-foreground">结果取反</div>
          <div class="mt-1 text-sm">{{ conditionNegateText }}</div>
        </div>
      </div>
    </div>
  </div>
</template>
