<script setup lang="ts">
import { computed } from 'vue';

/**
 * Harness 智能体（HARNESS）类型配置详情：HarnessConfig
 * @description 展示 HarnessConfig 独有字段与模型相关字段（systemPrompt / credentialCode /
 * modelCode / temperature / topP），缺省值按后端定义回显（maxIters=10 /
 * maxContextTokens=8000 / 文件系统·Shell·记忆工具=true）。
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const cfg = computed(() => (props.config ?? {}) as Record<string, unknown>);

/** 布尔开关：未配置时按后端缺省值回显（默认开启项缺省「是」，默认关闭项缺省「否」） */
function yesNo(value: unknown, def: boolean): string {
  if (value === undefined || value === null) {
    return def ? '是' : '否';
  }
  return value ? '是' : '否';
}

const fields = computed(() => [
  { label: '最大推理轮次', value: cfg.value.maxIters ?? '10（默认）' },
  { label: '上下文 Token 预算', value: cfg.value.maxContextTokens ?? '8000（默认）' },
  { label: 'Workspace 路径', value: (cfg.value.workspacePath as string) || '默认' },
  { label: '凭证编码', value: (cfg.value.credentialCode as string) || '-' },
  { label: '模型编码', value: (cfg.value.modelCode as string) || '-' },
  { label: '温度', value: cfg.value.temperature ?? '默认' },
  { label: 'topP', value: cfg.value.topP ?? '默认' },
  { label: '文件系统工具', value: yesNo(cfg.value.filesystemToolsEnabled, true) },
  { label: 'Shell 执行工具', value: yesNo(cfg.value.shellToolEnabled, true) },
  { label: '记忆工具', value: yesNo(cfg.value.memoryToolsEnabled, true) },
  { label: 'Plan 模式', value: yesNo(cfg.value.planModeEnabled, false) },
  { label: '子 Agent 调度', value: yesNo(cfg.value.subagentsEnabled, false) },
]);
</script>

<template>
  <div class="grid grid-cols-2 gap-x-6 gap-y-4">
    <div
      v-for="f in fields"
      :key="f.label"
      :class="['Workspace 路径', '凭证编码', '模型编码'].includes(f.label) ? 'col-span-2' : ''"
    >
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
