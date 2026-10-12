<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { CredentialDTO } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, InputNumber, Select, Spin } from 'ant-design-vue';

import { getCredentialListApi } from '#/api';

/**
 * 模型相关配置面板（系统提示词 / 凭证 / 模型 / 温度 / topP）
 * @description REACT / LLM_ROUTING / SUPERVISOR 三种类型都包含这组“模型参数”，
 * 故抽成共享子面板；父级类型组件内联自身独有字段后，聚合本面板的 validate()/getConfig()。
 * 注意：模型参数在 agent-server 侧随类型内聚在 config（键为 credentialCode / modelCode 等），而非主表字段。
 */

const props = withDefaults(
  defineProps<{
    /** 编辑态回填的配置（与父级共享同一份 config 对象） */
    config?: Record<string, unknown> | null;
    /** 是否展示「系统提示词」字段：LLM 路由等类型由框架内置提示词，无需暴露 */
    showSystemPrompt?: boolean;
    /** 凭证/模型是否必填：FLOW 类型仅当含 LLM 语义分支时才必填，故允许关闭 */
    required?: boolean;
  }>(),
  {
    config: null,
    showSystemPrompt: true,
    required: true,
  },
);

const formRef = ref();
const loading = ref(false);

const form = reactive<{
  credentialCode?: string;
  modelCode?: string;
  systemPrompt: string;
  temperature?: number;
  topP?: number;
}>({
  credentialCode: undefined,
  modelCode: undefined,
  systemPrompt: '',
  temperature: undefined,
  topP: undefined,
});

/** antd Select 选项 */
type SelectOption = { label: string; value: string };

const credentialList = ref<CredentialDTO[]>([]);
const credentialOptions = ref<SelectOption[]>([]);

/** 模型下拉：随所选凭证联动 */
const modelOptions = computed<SelectOption[]>(() => {
  const credential = credentialList.value.find(
    (item) => item.code === form.credentialCode,
  );
  return (credential?.models ?? []).map((model) => ({
    label: model.name ?? model.code ?? '-',
    value: model.code ?? '',
  }));
});

/**
 * 校验规则
 * @description 凭证与模型必填：ReAct / LLM 路由 / Supervisor 三种形态都会在构建时
 * 用 credentialCode + modelCode 去选模型（agent-server 侧 credentialCode 为空直接报
 * “模型凭证Code不能为空”，选不到模型则报“找不到模型[]-[]”），故不允许留空。
 */
const rules = computed<Record<string, RuleObject | RuleObject[]>>(() => {
  const result: Record<string, RuleObject | RuleObject[]> = {};
  // 凭证/模型必填性由 required 控制（FLOW 类型仅在含 LLM 分支时要求）
  if (props.required) {
    result.credentialCode = [
      { required: true, message: '请选择模型凭证', trigger: 'change' },
    ];
    result.modelCode = [
      { required: true, message: '请选择模型', trigger: 'change' },
    ];
  }
  // 仅当展示系统提示词时才校验必填
  if (props.showSystemPrompt) {
    result.systemPrompt = [
      { required: true, message: '请输入系统提示词', trigger: 'blur' },
    ];
  }
  return result;
});

/** 凭证项提示：无可用凭证时给出明确引导，避免必填项无从选择 */
const credentialExtra = computed(() => {
  if (loading.value) {
    return '凭证加载中…';
  }
  if (credentialOptions.value.length === 0) {
    return '暂无可用凭证，请先在「LLM 凭证管理」中创建';
  }
  return '必填，决定该智能体使用哪个供应商的模型服务';
});

/** 模型项提示：随凭证联动，凭证下无模型时提示先维护 */
const modelExtra = computed(() => {
  if (!form.credentialCode) {
    return '必填，请先选择凭证';
  }
  if (modelOptions.value.length === 0) {
    return '该凭证下暂无可用模型，请先在「LLM 凭证管理」中维护模型';
  }
  return '必填，决定该智能体调用的具体模型';
});

/** 后端 BigDecimal 字段（number | string | null）转前端 number | undefined */
function toNumberOrUndefined(
  value: number | string | null | undefined,
): number | undefined {
  if (value === undefined || value === null || value === '') {
    return undefined;
  }
  return typeof value === 'number' ? value : Number(value);
}

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    form.systemPrompt = (cfg.systemPrompt as string) ?? '';
    form.credentialCode = (cfg.credentialCode as string) || undefined;
    form.modelCode = (cfg.modelCode as string) || undefined;
    form.temperature = toNumberOrUndefined(cfg.temperature as never);
    form.topP = toNumberOrUndefined(cfg.topP as never);
  },
  { immediate: true },
);

/** 切换凭证时清空已选模型（不同凭证模型不互通） */
function onCredentialChange() {
  form.modelCode = undefined;
}

async function loadCredentials() {
  loading.value = true;
  try {
    const credentials = await getCredentialListApi({ needModels: true });
    credentialList.value = credentials;
    credentialOptions.value = credentials.map((item) => ({
      label: item.name ?? item.code ?? '-',
      value: item.code ?? '',
    }));
  } catch {
    credentialList.value = [];
    credentialOptions.value = [];
  } finally {
    loading.value = false;
  }
}

async function validate(): Promise<boolean> {
  try {
    await formRef.value?.validate();
    return true;
  } catch (error) {
    // 校验失败时滚动到首个错误项：抽屉内表单较长，避免必填提示落在视口外看不到
    const [firstError] =
      (error as { errorFields?: { name: (number | string)[] }[] })
        ?.errorFields ?? [];
    if (firstError?.name) {
      formRef.value?.scrollToField(firstError.name);
    }
    return false;
  }
}

function getConfig(): Record<string, unknown> | null {
  const config: Record<string, unknown> = {};
  // 未展示系统提示词的场景（如 LLM 路由）不接管该字段，避免误清空/覆盖
  if (props.showSystemPrompt) {
    const systemPrompt = form.systemPrompt.trim();
    if (systemPrompt) {
      config.systemPrompt = systemPrompt;
    }
  }
  if (form.credentialCode) {
    config.credentialCode = form.credentialCode;
  }
  if (form.modelCode) {
    config.modelCode = form.modelCode;
  }
  if (form.temperature !== undefined && form.temperature !== null) {
    config.temperature = form.temperature;
  }
  if (form.topP !== undefined && form.topP !== null) {
    config.topP = form.topP;
  }
  return Object.keys(config).length > 0 ? config : null;
}

defineExpose({ getConfig, validate });

loadCredentials();
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="formRef"
      :label-col="{ span: 6 }"
      :model="form"
      :rules="rules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item
        v-if="showSystemPrompt"
        label="系统提示词"
        name="systemPrompt"
        extra="该类型的思考/调度准则，必填"
      >
        <Input.TextArea
          v-model:value="form.systemPrompt"
          :auto-size="{ minRows: 3, maxRows: 8 }"
          placeholder="如 你是一个会自我反思的生活助手"
        />
      </Form.Item>
      <Form.Item label="凭证" name="credentialCode" :extra="credentialExtra">
        <Select
          v-model:value="form.credentialCode"
          allow-clear
          placeholder="请选择凭证"
          :options="credentialOptions"
          @change="onCredentialChange"
        />
      </Form.Item>
      <Form.Item label="模型" name="modelCode" :extra="modelExtra">
        <Select
          v-model:value="form.modelCode"
          allow-clear
          :disabled="!form.credentialCode"
          placeholder="请先选择凭证"
          :options="modelOptions"
        />
      </Form.Item>
      <Form.Item label="温度" name="temperature">
        <InputNumber
          v-model:value="form.temperature"
          :min="0"
          :step="0.1"
          class="w-full"
          placeholder="留空用模型默认值"
        />
      </Form.Item>
      <Form.Item label="topP" name="topP">
        <InputNumber
          v-model:value="form.topP"
          :min="0"
          :step="0.1"
          class="w-full"
          placeholder="留空用模型默认值"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
