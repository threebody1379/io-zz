<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Divider, Form, Input, InputNumber, Select, Switch } from 'ant-design-vue';

import { useAgentList } from '../composables/useAgentList';

/**
 * 循环（LOOP）类型配置表单：LoopConfig
 * 字段：subAgentCode / mode(COUNT|ARRAY|CONDITION) / maxCount / array / condition。
 * - COUNT：固定次数循环，maxCount 必填且大于 0；
 * - ARRAY：遍历消息中的 JSON 数组，maxCount 忽略；
 * - CONDITION：每轮结束后按 condition 判定，满足即退出；maxCount 为安全兜底（留空取默认 1000）。
 */

/** 循环策略 */
type LoopMode = 'ARRAY' | 'CONDITION' | 'COUNT';
/** 取文本的消息来源 */
type MessageSource = 'FIRST' | 'LAST' | 'LAST_USER';
/** 文本匹配方式 */
type MatchMode = 'CONTAINS' | 'ENDS_WITH' | 'EQUALS' | 'REGEX' | 'STARTS_WITH';

const props = defineProps<{
  config?: null | Record<string, unknown>;
}>();

const formRef = ref();
const form = reactive<{
  array: { path?: string; source?: MessageSource };
  condition: {
    match?: MatchMode;
    negate: boolean;
    source?: MessageSource;
    value?: string;
  };
  maxCount?: number;
  mode?: LoopMode;
  subAgentCode?: string;
}>({
  array: { path: undefined, source: undefined },
  condition: { match: undefined, negate: false, source: undefined, value: undefined },
  maxCount: undefined,
  mode: undefined,
  subAgentCode: undefined,
});

const modeOptions = [
  { label: '计数(COUNT)', value: 'COUNT' },
  { label: '数组(ARRAY)', value: 'ARRAY' },
  { label: '条件(CONDITION)', value: 'CONDITION' },
];

/** MessageSource：留空时后端默认 LAST */
const messageSourceOptions = [
  { label: '最后一条消息', value: 'LAST' },
  { label: '最后一条用户消息', value: 'LAST_USER' },
  { label: '第一条消息', value: 'FIRST' },
];

/** Match：留空时后端默认 CONTAINS */
const matchOptions = [
  { label: '包含(CONTAINS)', value: 'CONTAINS' },
  { label: '相等(EQUALS)', value: 'EQUALS' },
  { label: '以指定内容开头(STARTS_WITH)', value: 'STARTS_WITH' },
  { label: '以指定内容结尾(ENDS_WITH)', value: 'ENDS_WITH' },
  { label: '正则匹配(REGEX)', value: 'REGEX' },
];

/** COUNT 模式 maxCount 必填 */
const isCount = computed(() => form.mode === 'COUNT');
/** ARRAY 模式 maxCount 忽略 */
const isArray = computed(() => form.mode === 'ARRAY');
/** CONDITION 模式需要终止条件 */
const isCondition = computed(() => form.mode === 'CONDITION');

const { load, options } = useAgentList();

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    form.subAgentCode = (cfg.subAgentCode as string) || undefined;
    form.mode = (cfg.mode as LoopMode) || undefined;
    form.maxCount =
      cfg.maxCount === undefined || cfg.maxCount === null
        ? undefined
        : Number(cfg.maxCount);

    const array = (cfg.array ?? {}) as Record<string, unknown>;
    form.array.source = (array.source as MessageSource) || undefined;
    form.array.path = (array.path as string) || undefined;

    const condition = (cfg.condition ?? {}) as Record<string, unknown>;
    form.condition.source = (condition.source as MessageSource) || undefined;
    form.condition.match = (condition.match as MatchMode) || undefined;
    form.condition.value = (condition.value as string) || undefined;
    form.condition.negate = condition.negate === true;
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

function getConfig(): null | Record<string, unknown> {
  const config: Record<string, unknown> = {};
  if (form.subAgentCode) {
    config.subAgentCode = form.subAgentCode;
  }
  if (form.mode) {
    config.mode = form.mode;
  }
  // maxCount：COUNT 必填；CONDITION 为可选兜底；ARRAY 忽略
  if (!isArray.value && form.maxCount !== undefined && form.maxCount !== null) {
    config.maxCount = form.maxCount;
  }
  if (isArray.value) {
    const array: Record<string, unknown> = {};
    if (form.array.source) {
      array.source = form.array.source;
    }
    if (form.array.path?.trim()) {
      array.path = form.array.path.trim();
    }
    if (Object.keys(array).length > 0) {
      config.array = array;
    }
  }
  if (isCondition.value) {
    const condition: Record<string, unknown> = {};
    if (form.condition.source) {
      condition.source = form.condition.source;
    }
    if (form.condition.match) {
      condition.match = form.condition.match;
    }
    if (form.condition.value?.trim()) {
      condition.value = form.condition.value.trim();
    }
    if (form.condition.negate) {
      condition.negate = true;
    }
    config.condition = condition;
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
    :wrapper-col="{ span: 18 }"
  >
    <Form.Item
      label="循环智能体"
      name="subAgentCode"
      :rules="[
        { required: true, message: '请选择循环执行的子智能体', trigger: 'change' },
      ]"
      extra="被重复执行的子智能体（有且仅有一个）"
    >
      <Select
        v-model:value="form.subAgentCode"
        allow-clear
        :options="options"
        placeholder="请选择循环执行的子智能体"
      />
    </Form.Item>
    <Form.Item
      label="循环模式"
      name="mode"
      :rules="[{ required: true, message: '请选择循环模式', trigger: 'change' }]"
    >
      <Select
        v-model:value="form.mode"
        :options="modeOptions"
        placeholder="COUNT=按次数；ARRAY=按数组；CONDITION=按条件"
      />
    </Form.Item>

    <!-- COUNT：固定循环次数 -->
    <Form.Item
      v-if="isCount"
      label="循环次数"
      name="maxCount"
      :rules="[
        { required: true, message: '请输入循环次数', trigger: 'blur' },
        { type: 'number', min: 1, message: '循环次数必须大于 0', trigger: 'blur' },
      ]"
      extra="固定循环次数，必须大于 0"
    >
      <InputNumber
        v-model:value="form.maxCount"
        :min="1"
        class="w-full"
        placeholder="循环执行次数"
      />
    </Form.Item>

    <!-- ARRAY：从消息中解析 JSON 数组遍历 -->
    <template v-if="isArray">
      <Form.Item
        label="数组来源"
        :name="['array', 'source']"
        extra="待遍历 JSON 数组取自哪条消息；留空默认最后一条消息"
      >
        <Select
          v-model:value="form.array.source"
          allow-clear
          :options="messageSourceOptions"
          placeholder="最后一条消息（默认）"
        />
      </Form.Item>
      <Form.Item
        label="字段路径"
        :name="['array', 'path']"
        extra="点号分隔的 JSON 路径，如 data.items；留空表示文本本身即 JSON 数组"
      >
        <Input
          v-model:value="form.array.path"
          allow-clear
          placeholder="如 data.items（可留空）"
        />
      </Form.Item>
    </template>

    <!-- CONDITION：每轮结束按条件判定是否退出 -->
    <template v-if="isCondition">
      <Form.Item
        label="最大循环次数"
        name="maxCount"
        :rules="[
          { type: 'number', min: 1, message: '循环次数必须大于 0', trigger: 'blur' },
        ]"
        extra="安全兜底的最大轮数，留空取默认 1000"
      >
        <InputNumber
          v-model:value="form.maxCount"
          :min="1"
          class="w-full"
          placeholder="留空取默认 1000"
        />
      </Form.Item>
      <Divider orientation="left">终止条件</Divider>
      <Form.Item
        label="消息来源"
        :name="['condition', 'source']"
        extra="从哪条消息取文本做判定；留空默认最后一条消息"
      >
        <Select
          v-model:value="form.condition.source"
          allow-clear
          :options="messageSourceOptions"
          placeholder="最后一条消息（默认）"
        />
      </Form.Item>
      <Form.Item
        label="匹配方式"
        :name="['condition', 'match']"
        extra="留空默认包含(CONTAINS)"
      >
        <Select
          v-model:value="form.condition.match"
          allow-clear
          :options="matchOptions"
          placeholder="包含(CONTAINS，默认)"
        />
      </Form.Item>
      <Form.Item
        label="匹配内容"
        :name="['condition', 'value']"
        :rules="[
          { required: true, message: '请输入匹配内容', trigger: 'blur' },
        ]"
        extra="匹配方式为正则时填正则表达式；判定为真即退出循环"
      >
        <Input
          v-model:value="form.condition.value"
          allow-clear
          placeholder="判定为真即退出循环"
        />
      </Form.Item>
      <Form.Item
        label="结果取反"
        :name="['condition', 'negate']"
        extra="开启后取反：条件不满足时才退出循环"
      >
        <Switch v-model:checked="form.condition.negate" />
      </Form.Item>
    </template>
  </Form>
</template>
