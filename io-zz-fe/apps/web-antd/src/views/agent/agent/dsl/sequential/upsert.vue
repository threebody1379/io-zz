<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue';

import { Form, Input, Select, Switch } from 'ant-design-vue';

import { useAgentList } from '../composables/useAgentList';
import SequentialPipeline from './components/SequentialPipeline.vue';

/**
 * 顺序执行（SEQUENTIAL）类型配置表单：SequentialConfig
 * 字段：subAgentCodes(List，按序执行) / passResultMode(上游结果传递方式) / passResultTemplate(注入模板)
 *      / outputLast(是否以末位子智能体作为输出)。
 * @description 上方用 Select 增删子智能体并配置结果传递方式与输出节点，下方用 SequentialPipeline 以图标链路
 * 可视化执行顺序，并支持在链路中直接上移/下移/移除（与 Select 共用 form.subAgentCodes 单一数据源）。
 */

/** 上游结果向下传递方式（对齐后端 SequentialConfig.PassResultMode） */
const PASS_RESULT_MODE_OPTIONS = [
  {
    value: 'NONE',
    label: '不传递（默认）',
    desc: '各子智能体相互独立，互不影响',
  },
  {
    value: 'INCLUDE_CONTENTS',
    label: '透传上下文',
    desc: '上游消息整体透传给下游（框架 includeContents 开关）',
  },
  {
    value: 'INSTRUCTION',
    label: '指令注入',
    desc: '把上一个 Agent 的输出按模板注入下游指令',
  },
];

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
const form = reactive<{
  outputLast: boolean;
  passResultMode: string;
  passResultTemplate: string;
  subAgentCodes: string[];
}>({
  outputLast: false,
  passResultMode: 'NONE',
  passResultTemplate: '',
  subAgentCodes: [],
});

const { load, options } = useAgentList();

/** INSTRUCTION 模式下才需要模板，其余模式隐藏 */
const showTemplate = ref(false);
watch(
  () => form.passResultMode,
  (mode) => {
    showTemplate.value = mode === 'INSTRUCTION';
  },
  { immediate: true },
);

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    form.subAgentCodes = Array.isArray(cfg.subAgentCodes)
      ? (cfg.subAgentCodes as string[])
      : [];
    form.passResultMode = (cfg.passResultMode as string) || 'NONE';
    form.passResultTemplate = (cfg.passResultTemplate as string) ?? '';
    // 后端默认 false/null，即输出节点不明确
    form.outputLast = cfg.outputLast === true;
  },
  { immediate: true },
);

onMounted(load);

async function validate(): Promise<boolean> {
  try {
    await formRef.value?.validate();
    return true;
  } catch {
    return false;
  }
}

/** 链路内上移/下移：原地交换位置 */
function handleMove(from: number, to: number) {
  const codes = [...form.subAgentCodes];
  if (from < 0 || from >= codes.length || to < 0 || to >= codes.length) {
    return;
  }
  const [moved] = codes.splice(from, 1);
  codes.splice(to, 0, moved as string);
  form.subAgentCodes = codes;
}

function handleRemove(code: string) {
  form.subAgentCodes = form.subAgentCodes.filter((item) => item !== code);
}

function getConfig(): Record<string, unknown> | null {
  const config: Record<string, unknown> = {};
  if (form.subAgentCodes.length > 0) {
    config.subAgentCodes = form.subAgentCodes;
  }
  // 仅当非默认方式时落库，NONE 由后端兜底
  if (form.passResultMode && form.passResultMode !== 'NONE') {
    config.passResultMode = form.passResultMode;
  }
  // 仅 INSTRUCTION 且填写了模板时才落库，留空由后端取默认模板
  if (form.passResultMode === 'INSTRUCTION' && form.passResultTemplate.trim()) {
    config.passResultTemplate = form.passResultTemplate.trim();
  }
  // 恒落库：编辑时关闭开关必须显式传 false，否则旧值 true 无法清除
  config.outputLast = form.outputLast;
  return Object.keys(config).length > 0 ? config : null;
}

defineExpose({ getConfig, validate });
</script>

<template>
  <Form
    ref="formRef"
    :label-col="{ span: 6 }"
    :model="form"
    :wrapper-col="{ span: 18 }"
  >
    <Form.Item
      label="子智能体"
      name="subAgentCodes"
      :rules="[
        {
          required: true,
          message: '请至少选择一个子智能体',
          trigger: 'change',
          type: 'array',
          min: 1,
        },
      ]"
      extra="按从上到下的顺序依次执行这些子智能体"
    >
      <Select
        v-model:value="form.subAgentCodes"
        mode="multiple"
        :options="options"
        placeholder="请选择顺序执行的子智能体"
      />
    </Form.Item>

    <Form.Item label="结果传递" name="passResultMode">
      <Select
        v-model:value="form.passResultMode"
        :options="PASS_RESULT_MODE_OPTIONS"
        placeholder="请选择上游结果传递方式"
      />
      <p class="mt-1 text-xs text-muted-foreground">
        {{
          PASS_RESULT_MODE_OPTIONS.find(
            (item) => item.value === form.passResultMode,
          )?.desc
        }}
      </p>
    </Form.Item>

    <Form.Item
      v-if="showTemplate"
      label="注入模板"
      name="passResultTemplate"
      extra="{output} 会被替换为上一个 Agent 的输出；留空使用默认模板"
    >
      <Input.TextArea
        v-model:value="form.passResultTemplate"
        :auto-size="{ minRows: 2, maxRows: 6 }"
        placeholder="上一个 Agent 的输出：&#10;{output}&#10;"
      />
    </Form.Item>

    <Form.Item
      label="末位输出"
      name="outputLast"
      extra="开启后以最后一个子智能体作为输出节点（outputAgentCode 取其编码）；关闭时输出节点不明确"
    >
      <Switch
        v-model:checked="form.outputLast"
        :disabled="form.subAgentCodes.length === 0"
      />
    </Form.Item>
  </Form>

  <!-- 执行顺序可视化：与上方 Select 双向联动，可直接调整次序；顶部实时标注结果传递方式与输出节点 -->
  <SequentialPipeline
    :codes="form.subAgentCodes"
    :pass-mode="form.passResultMode"
    :pass-template="
      form.passResultMode === 'INSTRUCTION' ? form.passResultTemplate : ''
    "
    :output-last="form.outputLast"
    editable
    @move="handleMove"
    @remove="handleRemove"
  />
</template>
