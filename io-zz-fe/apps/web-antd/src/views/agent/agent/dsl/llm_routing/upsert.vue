<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Button, Form, Input, Select } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../composables/useAgentList';
import ModelConfigPanel from '../components/ModelConfigPanel.vue';
import LlmRoutingPipeline from './components/LlmRoutingPipeline.vue';

/**
 * LLM 路由（LLM_ROUTING）类型配置表单：LlmRoutingConfig
 * 字段：subAgents(List<RoutingSubAgent{code,capability}>) / instruction / fallbackAgent + 模型相关（复用 ModelConfigPanel）。
 * @description 每个候选子智能体可单独指定「路由能力描述（capability）」，它会在路由时覆盖子智能体自身
 * description（仅影响展示、不改子智能体配置）；instruction 为空由框架用内置提示词并自动列出候选。
 * 下方用 LlmRoutingPipeline 可视化「用户请求 → LLM 路由判断 → 候选」链路并实时联动。
 */

interface SubAgentFormItem {
  capability: string;
  code: string;
}

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
const modelRef = ref<InstanceType<typeof ModelConfigPanel>>();
const form = reactive<{
  fallbackAgent?: string;
  instruction: string;
  subAgents: SubAgentFormItem[];
}>({
  fallbackAgent: undefined,
  instruction: '',
  subAgents: [],
});

const { agents, load } = useAgentList();

/** 候选子智能体下拉：名称 + 类型，便于挑选可路由的专家 */
const agentOptions = computed(() =>
  agents.value.map((item) => ({
    label: `${item.name ?? item.code ?? '-'}（${item.type ?? '未知'}）`,
    value: item.code ?? '',
  })),
);

/** 子智能体编码 → 自身 description，供 capability 占位提示 */
function descriptionOf(code?: string): string | undefined {
  if (!code) {
    return undefined;
  }
  return agents.value.find((item) => item.code === code)?.description;
}

/** 候选子智能体校验：至少一个已选择 code */
function subAgentsValidator(_rule: RuleObject, value: SubAgentFormItem[]) {
  return Array.isArray(value) && value.some((item) => item?.code)
    ? Promise.resolve()
    : Promise.reject(new Error('请至少添加一个候选子智能体'));
}

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    const rawSubs = Array.isArray(cfg.subAgents) ? cfg.subAgents : null;
    if (rawSubs && rawSubs.length > 0) {
      form.subAgents = rawSubs.map((item: Record<string, unknown>) => ({
        capability: (item.capability as string) ?? '',
        code: (item.code as string) ?? '',
      }));
    } else if (
      Array.isArray(cfg.subAgentCodes) &&
      cfg.subAgentCodes.length > 0
    ) {
      // 兼容旧字段：未配置 subAgents 时回退到 subAgentCodes
      form.subAgents = (cfg.subAgentCodes as string[]).map((code) => ({
        capability: '',
        code,
      }));
    } else {
      form.subAgents = [];
    }
    form.instruction = (cfg.instruction as string) ?? '';
    form.fallbackAgent = (cfg.fallbackAgent as string) || undefined;
  },
  { immediate: true },
);

onMounted(load);

/** 新增一个候选行（默认空 code，等待选择） */
function addSubAgent() {
  form.subAgents.push({ capability: '', code: '' });
}

/** 移除指定候选行 */
function removeSubAgent(index: number) {
  form.subAgents.splice(index, 1);
}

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
  const subAgents = form.subAgents
    .filter((item) => item.code)
    .map((item) => ({
      capability: item.capability.trim(),
      code: item.code,
    }));
  if (subAgents.length > 0) {
    config.subAgents = subAgents;
  }
  // 恒下发（含空串）：编辑时清空自定义指令必须显式传空，否则旧值无法清除
  config.instruction = form.instruction.trim();
  if (form.fallbackAgent) {
    config.fallbackAgent = form.fallbackAgent;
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
    <!-- 候选子智能体（每个可独立配置 capability） -->
    <Form.Item
      label="候选子智能体"
      name="subAgents"
      :rules="[{ validator: subAgentsValidator }]"
      extra="LLM 将依据能力描述把请求路由到最合适的专家；可逐个覆盖其路由能力描述"
    >
      <div class="space-y-2">
        <div
          v-for="(item, index) in form.subAgents"
          :key="index"
          class="flex items-start gap-2 rounded-md border border-border bg-muted/40 p-2"
        >
          <div class="flex-1 space-y-2">
            <Select
              v-model:value="item.code"
              :options="agentOptions"
              placeholder="选择候选子智能体"
              show-search
              :filter-option="
                (input: string, option: any) =>
                  String(option?.label ?? '')
                    .toLowerCase()
                    .includes(input.toLowerCase())
              "
            />
            <Input
              v-model:value="item.capability"
              :placeholder="
                descriptionOf(item.code)
                  ? `路由能力描述，留空则用：${descriptionOf(item.code)}`
                  : '路由能力描述（留空使用子智能体自身描述）'
              "
            />
          </div>
          <IconifyIcon
            class="mt-2 shrink-0 cursor-pointer text-muted-foreground transition-colors hover:text-destructive"
            icon="lucide:trash-2"
            @click="removeSubAgent(index)"
          />
        </div>

        <Button type="dashed" block @click="addSubAgent">
          <IconifyIcon icon="lucide:plus" />
          添加候选子智能体
        </Button>
      </div>
    </Form.Item>

    <!-- 路由指令 -->
    <Form.Item
      label="路由指令"
      name="instruction"
      extra="追加到用户消息后的路由说明；为空由框架用内置提示词并自动列出候选子智能体"
    >
      <Input.TextArea
        v-model:value="form.instruction"
        :auto-size="{ minRows: 3, maxRows: 8 }"
        placeholder="如 根据用户问题领域将请求路由到对应专家智能体"
      />
    </Form.Item>

    <!-- 兜底智能体 -->
    <Form.Item
      label="兜底智能体"
      name="fallbackAgent"
      extra="无匹配候选时执行的智能体（当前版本仅透传，不参与路由决策）"
    >
      <Select
        v-model:value="form.fallbackAgent"
        allow-clear
        :options="agentOptions"
        placeholder="留空则无兜底"
        show-search
        :filter-option="
          (input: string, option: any) =>
            String(option?.label ?? '')
              .toLowerCase()
              .includes(input.toLowerCase())
        "
      />
    </Form.Item>

    <ModelConfigPanel ref="modelRef" :config="props.config" :show-system-prompt="false" />
  </Form>

  <!-- 路由流程可视化：与上方表单双向联动，实时反映候选、能力描述与兜底 -->
  <LlmRoutingPipeline
    class="mt-3"
    :fallback-agent="form.fallbackAgent"
    :instruction="form.instruction"
    :sub-agents="form.subAgents"
    title="候选子智能体（LLM 路由）"
  />
</template>
