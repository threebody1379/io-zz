<script setup lang="ts">
import { computed } from 'vue';

/**
 * A2A 远程智能体（A2A）类型配置详情：A2aConfig
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

const fields = computed(() => [
  { label: '远程地址', value: (cfg.value.url as string) || '-' },
  { label: 'Card 路径', value: (cfg.value.agentCardPath as string) || '默认' },
  // 后端默认共享（true）：未配置时展示为「是」
  { label: '共享状态', value: cfg.value.shareState === false ? '否' : '是' },
]);
</script>

<template>
  <div class="grid grid-cols-2 gap-x-6 gap-y-4">
    <div v-for="f in fields" :key="f.label" :class="f.label === '远程地址' ? 'col-span-2' : ''">
      <div class="text-xs text-muted-foreground">{{ f.label }}</div>
      <div class="mt-1 break-all text-sm">{{ f.value }}</div>
    </div>
    <div class="col-span-2">
      <div class="text-xs text-muted-foreground">系统提示词</div>
      <pre
        class="mt-1 max-h-60 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ (cfg.systemPrompt as string) || '-' }}</pre
      >
    </div>
  </div>
</template>
