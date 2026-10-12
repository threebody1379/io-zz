<script setup lang="ts">
import { computed } from 'vue';

/**
 * ReAct（REACT）类型配置详情：ReActConfig
 * @description 展示 REACT 私有配置：供应商/模型/温度/topP/系统提示词/输出 Schema
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

const outputSchemaText = computed(() => {
  const schema = cfg.value.outputSchema;
  if (!schema) {
    return '';
  }
  try {
    return JSON.stringify(schema, null, 2);
  } catch {
    return String(schema);
  }
});
</script>

<template>
  <div class="grid grid-cols-2 gap-x-6 gap-y-4">
    <div>
      <div class="text-xs text-muted-foreground">凭证</div>
      <div class="mt-1 break-all text-sm">
        {{ cfg.credentialCode || '-' }}
      </div>
    </div>
    <div>
      <div class="text-xs text-muted-foreground">模型</div>
      <div class="mt-1 break-all text-sm">
        {{ cfg.modelCode || '-' }}
      </div>
    </div>
    <div>
      <div class="text-xs text-muted-foreground">采样温度</div>
      <div class="mt-1 break-all text-sm">
        {{ cfg.temperature ?? '-' }}
      </div>
    </div>
    <div>
      <div class="text-xs text-muted-foreground">topP</div>
      <div class="mt-1 break-all text-sm">
        {{ cfg.topP ?? '-' }}
      </div>
    </div>
    <div class="col-span-2">
      <div class="text-xs text-muted-foreground">系统提示词</div>
      <pre
        class="mt-1 max-h-60 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ cfg.systemPrompt || '-' }}</pre>
    </div>
    <div v-if="outputSchemaText" class="col-span-2">
      <div class="text-xs text-muted-foreground">输出 Schema</div>
      <pre
        class="mt-1 max-h-60 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ outputSchemaText }}</pre>
    </div>
  </div>
</template>
