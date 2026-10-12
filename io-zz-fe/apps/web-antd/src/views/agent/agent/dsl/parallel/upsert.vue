<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Form, Input, InputNumber, Select } from 'ant-design-vue';

import { useAgentList } from '../composables/useAgentList';
import ParallelPipeline from './components/ParallelPipeline.vue';

/**
 * 并行执行（PARALLEL）类型配置表单：ParallelConfig
 * 字段：subAgentCodes(2~10 个并行子智能体) / mergeStrategy(合并策略) / separator(拼接分隔符)
 *      / maxConcurrency(最大并发数) / mergeAgentCode(合并智能体)。
 * @description 上方配置并行分支与合并方式，下方用 ParallelPipeline 可视化「分发 → N 路并行 →
 * 合并 → 输出」链路；配置合并智能体后链路尾部会追加该节点（后端拼成 SequentialAgent 汇总）。
 */

/** 结果合并策略（对齐后端 ParallelConfig.MergeStrategy） */
const MERGE_STRATEGY_OPTIONS = [
  {
    value: 'DEFAULT',
    label: '默认合并',
    desc: '由框架按默认规则汇总各分支结果',
  },
  {
    value: 'LIST',
    label: '列表合并',
    desc: '各分支结果以列表形式汇总输出',
  },
  {
    value: 'CONCATENATION',
    label: '文本拼接',
    desc: '各分支结果按分隔符拼接为一段文本',
  },
];

type MergeStrategy = 'CONCATENATION' | 'DEFAULT' | 'LIST';

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
const form = reactive<{
  maxConcurrency?: number;
  mergeAgentCode?: string;
  mergeStrategy: MergeStrategy;
  separator?: string;
  subAgentCodes: string[];
}>({
  maxConcurrency: undefined,
  mergeAgentCode: undefined,
  mergeStrategy: 'DEFAULT',
  separator: undefined,
  subAgentCodes: [],
});

const { agents, load } = useAgentList();

/** 子智能体下拉：名称 + 类型，便于识别可独立成节点的形态（REACT / A2A 等） */
const agentOptions = computed(() =>
  agents.value.map((item) => ({
    label: `${item.name ?? item.code ?? '-'}（${item.type ?? '未知'}）`,
    value: item.code ?? '',
  })),
);

/** 仅「文本拼接」策略下需要分隔符 */
const showSeparator = computed(() => form.mergeStrategy === 'CONCATENATION');

/** 合并智能体下拉搜索：按名称 / 类型匹配 */
function filterAgentOption(input: string, option?: { label?: string }) {
  return String(option?.label ?? '')
    .toLowerCase()
    .includes(input.toLowerCase());
}

/** 当前策略的说明文案 */
const strategyDesc = computed(
  () =>
    MERGE_STRATEGY_OPTIONS.find((item) => item.value === form.mergeStrategy)
      ?.desc ?? '',
);

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    form.subAgentCodes = Array.isArray(cfg.subAgentCodes)
      ? (cfg.subAgentCodes as string[])
      : [];
    form.mergeStrategy = (cfg.mergeStrategy as MergeStrategy) || 'DEFAULT';
    form.separator = (cfg.separator as string) ?? undefined;
    form.maxConcurrency =
      cfg.maxConcurrency === undefined || cfg.maxConcurrency === null
        ? undefined
        : Number(cfg.maxConcurrency);
    form.mergeAgentCode = (cfg.mergeAgentCode as string) || undefined;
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

function getConfig(): Record<string, unknown> | null {
  const config: Record<string, unknown> = {};
  if (form.subAgentCodes.length > 0) {
    config.subAgentCodes = form.subAgentCodes;
  }
  config.mergeStrategy = form.mergeStrategy;
  // 仅文本拼接下有意义；留空由后端取默认（换行），故此处保留原值不做 trim
  if (showSeparator.value && form.separator) {
    config.separator = form.separator;
  }
  // 恒下发（含 null）：编辑时能显式清除已配置的并发上限
  config.maxConcurrency = form.maxConcurrency ?? null;
  // 恒下发（可为空串）：编辑时能显式解除合并智能体
  config.mergeAgentCode = form.mergeAgentCode?.trim() || '';
  return config;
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
          message: '请选择 2~10 个并行执行的子智能体',
          trigger: 'change',
          type: 'array',
          min: 2,
          max: 10,
        },
      ]"
      extra="2~10 个，同时并行执行；需为 REACT / A2A 这类可独立成节点的子智能体"
    >
      <Select
        v-model:value="form.subAgentCodes"
        mode="multiple"
        :options="agentOptions"
        placeholder="请选择并行执行的子智能体"
      />
    </Form.Item>

    <Form.Item label="合并策略" name="mergeStrategy">
      <Select
        v-model:value="form.mergeStrategy"
        :options="MERGE_STRATEGY_OPTIONS"
        placeholder="请选择结果合并策略"
      />
      <p class="mt-1 text-xs text-muted-foreground">{{ strategyDesc }}</p>
    </Form.Item>

    <Form.Item
      v-if="showSeparator"
      label="拼接分隔符"
      name="separator"
      extra="仅「文本拼接」策略生效；留空使用默认换行"
    >
      <Input.TextArea
        v-model:value="form.separator"
        :auto-size="{ minRows: 2, maxRows: 4 }"
        placeholder="可输入换行、逗号等，如：&#10;---&#10;"
      />
    </Form.Item>

    <Form.Item
      label="最大并发数"
      name="maxConcurrency"
      extra="留空表示不限制并发"
    >
      <InputNumber
        v-model:value="form.maxConcurrency"
        class="w-full"
        :min="1"
        :precision="0"
        placeholder="不限制"
      />
    </Form.Item>

    <Form.Item
      label="合并智能体"
      name="mergeAgentCode"
      extra="配置后由该智能体对并行结果做最终汇总（最终输出取它）；留空直接返回并行结果"
    >
      <Select
        v-model:value="form.mergeAgentCode"
        allow-clear
        :options="agentOptions"
        placeholder="留空则直接输出并行结果"
        :filter-option="filterAgentOption"
        show-search
      />
    </Form.Item>
  </Form>

  <!-- 执行流程可视化：与上方表单双向联动，实时反映分支、并发与合并链路 -->
  <ParallelPipeline
    class="mt-3"
    :codes="form.subAgentCodes"
    :max-concurrency="form.maxConcurrency"
    :merge-agent-code="form.mergeAgentCode"
    :merge-strategy="form.mergeStrategy"
  />
</template>
