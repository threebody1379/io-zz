<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import { reactive, ref, watch } from 'vue';

import { Form, Input, InputNumber, Switch } from 'ant-design-vue';

import ModelConfigPanel from '../components/ModelConfigPanel.vue';

/**
 * Harness 智能体（HARNESS）类型配置表单：HarnessConfig
 * @description 基于 AgentScope 2.0 HarnessAgent 的形态。模型相关字段（systemPrompt /
 * credentialCode / modelCode / temperature / topP）复用 AgentModelConfig，经
 * ../components/ModelConfigPanel.vue 录入；本组件负责 HarnessConfig 独有字段：
 * 最大推理轮次 / Workspace 路径 / 上下文 Token 预算 / 各能力开关。
 * 父级通过 ref 调用 validate() 校验、getConfig() 取回配置。
 */

const props = defineProps<{
  /** 编辑态回填的类型配置（AgentDslDTO.config） */
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
/** 共享模型配置面板引用 */
const modelRef = ref<InstanceType<typeof ModelConfigPanel>>();

const form = reactive<{
  filesystemToolsEnabled: boolean;
  maxContextTokens?: number;
  maxIters?: number;
  memoryToolsEnabled: boolean;
  planModeEnabled: boolean;
  shellToolEnabled: boolean;
  subagentsEnabled: boolean;
  workspacePath?: string;
}>({
  filesystemToolsEnabled: true,
  maxContextTokens: 8000,
  maxIters: 10,
  memoryToolsEnabled: true,
  planModeEnabled: false,
  shellToolEnabled: true,
  subagentsEnabled: false,
  workspacePath: undefined,
});

const rules: Record<string, RuleObject | RuleObject[]> = {};

/** 后端 number 字段（number | string | null）转前端 number | undefined */
function toNumberOrUndefined(value: unknown): number | undefined {
  if (value === undefined || value === null || value === '') {
    return undefined;
  }
  return typeof value === 'number' ? value : Number(value);
}

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    // 后端缺省值：maxIters=10 / maxContextTokens=8000 / 文件系统·Shell·记忆工具=true
    form.maxIters = toNumberOrUndefined(cfg.maxIters as never) ?? 10;
    form.maxContextTokens = toNumberOrUndefined(cfg.maxContextTokens as never) ?? 8000;
    form.filesystemToolsEnabled =
      cfg.filesystemToolsEnabled === undefined
        ? true
        : Boolean(cfg.filesystemToolsEnabled);
    form.shellToolEnabled =
      cfg.shellToolEnabled === undefined ? true : Boolean(cfg.shellToolEnabled);
    form.memoryToolsEnabled =
      cfg.memoryToolsEnabled === undefined ? true : Boolean(cfg.memoryToolsEnabled);
    form.planModeEnabled = Boolean(cfg.planModeEnabled);
    form.subagentsEnabled = Boolean(cfg.subagentsEnabled);
    form.workspacePath = (cfg.workspacePath as string) || undefined;
  },
  { immediate: true },
);

async function validate(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  const modelValid = await modelRef.value?.validate();
  if (modelValid === false) {
    return false;
  }
  return true;
}

function getConfig(): Record<string, unknown> | null {
  const modelConfig = modelRef.value?.getConfig() ?? null;
  const config: Record<string, unknown> = modelConfig ? { ...modelConfig } : {};
  if (form.maxIters !== undefined && form.maxIters !== null) {
    config.maxIters = form.maxIters;
  }
  if (form.workspacePath?.trim()) {
    config.workspacePath = form.workspacePath.trim();
  }
  if (form.maxContextTokens !== undefined && form.maxContextTokens !== null) {
    config.maxContextTokens = form.maxContextTokens;
  }
  // 布尔开关恒下发（缺失时后端按各自缺省值处理）
  config.filesystemToolsEnabled = form.filesystemToolsEnabled;
  config.shellToolEnabled = form.shellToolEnabled;
  config.memoryToolsEnabled = form.memoryToolsEnabled;
  config.planModeEnabled = form.planModeEnabled;
  config.subagentsEnabled = form.subagentsEnabled;
  return Object.keys(config).length > 0 ? config : null;
}

defineExpose({ getConfig, validate });
</script>

<template>
  <Form
    ref="formRef"
    :label-col="{ span: 6 }"
    :model="form"
    :rules="rules"
    :wrapper-col="{ span: 18 }"
  >
    <ModelConfigPanel ref="modelRef" :config="props.config" />
    <Form.Item
      label="最大推理轮次"
      name="maxIters"
      extra="ReAct 循环上限，缺省 10"
    >
      <InputNumber v-model:value="form.maxIters" :min="1" class="w-full" />
    </Form.Item>
    <Form.Item
      label="Workspace 路径"
      name="workspacePath"
      extra="留空使用 AgentScope 默认工作目录（${user.dir}/.agentscope/workspace）"
    >
      <Input
        v-model:value="form.workspacePath"
        placeholder="如 /data/agentscope/workspace"
      />
    </Form.Item>
    <Form.Item
      label="上下文 Token 预算"
      name="maxContextTokens"
      extra="Workspace 上下文最大 token 预算，缺省 8000"
    >
      <InputNumber
        v-model:value="form.maxContextTokens"
        :min="1"
        class="w-full"
      />
    </Form.Item>
    <Form.Item label="文件系统工具">
      <Switch v-model:checked="form.filesystemToolsEnabled" />
    </Form.Item>
    <Form.Item label="Shell 执行工具">
      <Switch v-model:checked="form.shellToolEnabled" />
    </Form.Item>
    <Form.Item label="记忆工具">
      <Switch v-model:checked="form.memoryToolsEnabled" />
    </Form.Item>
    <Form.Item label="Plan 模式">
      <Switch v-model:checked="form.planModeEnabled" />
    </Form.Item>
    <Form.Item label="子 Agent 调度">
      <Switch v-model:checked="form.subagentsEnabled" />
    </Form.Item>
  </Form>
</template>
