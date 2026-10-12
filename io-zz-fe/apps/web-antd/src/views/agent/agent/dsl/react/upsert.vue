<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message } from 'ant-design-vue';

import ModelConfigPanel from '../components/ModelConfigPanel.vue';

/**
 * ReAct 智能体类型配置表单（AgentDsl.config 按类型私有字段存取）
 * @description 每种 agent 类型的配置字段不同，故按类型拆子组件：本组件负责 REACT 独有字段
 * （outputSchema），模型相关字段（systemPrompt/provider/model/temperature/topP）复用
 * ../components/ModelConfigPanel.vue。父级通过 ref 调用 validate() 校验、getConfig() 取回配置。
 */

const props = defineProps<{
  /** 编辑态回填的类型配置（AgentDslDTO.config） */
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
/** 共享模型配置面板引用 */
const modelRef = ref<InstanceType<typeof ModelConfigPanel>>();

const form = reactive<{ outputSchema: string }>({
  outputSchema: '',
});

const rules: Record<string, RuleObject | RuleObject[]> = {};

function stringifySchema(schema?: unknown): string {
  if (!schema) {
    return '';
  }
  try {
    return JSON.stringify(schema, null, 2);
  } catch {
    return '';
  }
}

watch(
  () => props.config,
  (config) => {
    form.outputSchema = stringifySchema(config?.outputSchema);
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
  const config: Record<string, unknown> = modelConfig
    ? { ...modelConfig }
    : {};
  const schemaText = form.outputSchema.trim();
  if (schemaText) {
    try {
      config.outputSchema = JSON.parse(schemaText) as Record<string, unknown>;
    } catch {
      message.error('输出 Schema 不是合法 JSON');
      return null;
    }
  }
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
      <Form.Item
        label="输出 Schema"
        name="outputSchema"
        extra="结构化输出约束，JSON 对象，留空表示不约束"
      >
        <Input.TextArea
          v-model:value="form.outputSchema"
          :auto-size="{ minRows: 3, maxRows: 8 }"
          placeholder="如 { &quot;answer&quot;: &quot;string&quot; }"
        />
      </Form.Item>
    </Form>
    <ModelConfigPanel ref="modelRef" :config="props.config" />
</template>
