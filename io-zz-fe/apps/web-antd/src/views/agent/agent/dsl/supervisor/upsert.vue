<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Button, Form, Input, Select } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../composables/useAgentList';
import ModelConfigPanel from '../components/ModelConfigPanel.vue';
import SupervisorPipeline from './components/SupervisorPipeline.vue';

/**
 * Supervisor 多智能体（SUPERVISOR）类型配置表单：SupervisorConfig
 * 字段：subAgents(List<SupervisorSubAgent{code,capability}>) + 模型相关（复用 ModelConfigPanel）。
 * @description 主管智能体由框架用当前智能体的模型与提示词自动构建（无需配置 mainAgentCode）；
 * 主管先决策再把任务分派给子智能体，子智能体执行完回到主管，可继续分派或输出 ["FINISH"] 结束。
 * 每个子智能体可单独指定「能力描述（capability）」，用于主管分派提示词时覆盖其自身 description。
 * 下方用 SupervisorPipeline 可视化循环调度链路并实时联动。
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
  subAgents: SubAgentFormItem[];
}>({
  subAgents: [],
});

const { agents, load } = useAgentList();

/** 子智能体下拉：名称 + 类型，便于挑选可调度的专家 */
const agentOptions = computed(() =>
  agents.value
    .filter((item) => item.code)
    .map((item) => ({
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

/** 子智能体校验：至少一个已选择 code */
function subAgentsValidator(_rule: RuleObject, value: SubAgentFormItem[]) {
  return Array.isArray(value) && value.some((item) => item?.code)
    ? Promise.resolve()
    : Promise.reject(new Error('请至少添加一个子智能体'));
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
  },
  { immediate: true },
);

onMounted(load);

/** 新增一个子智能体行（默认空 code，等待选择） */
function addSubAgent() {
  form.subAgents.push({ capability: '', code: '' });
}

/** 移除指定子智能体行 */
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
    <!-- 子智能体（每个可独立配置 capability） -->
    <Form.Item
      label="子智能体"
      name="subAgents"
      :rules="[{ validator: subAgentsValidator }]"
      extra="由主管调度的下属智能体；可逐个覆盖其能力描述（用于分派提示词展示）"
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
              placeholder="选择子智能体"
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
                  ? `能力描述，留空则用：${descriptionOf(item.code)}`
                  : '能力描述（留空使用子智能体自身描述）'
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
          添加子智能体
        </Button>
      </div>
    </Form.Item>

    <ModelConfigPanel ref="modelRef" :config="props.config" />
  </Form>

  <!-- 主管调度流程可视化：与上方表单双向联动，实时反映子智能体 -->
  <SupervisorPipeline
    class="mt-3"
    :sub-agents="form.subAgents"
    title="主管调度流程（Supervisor）"
  />
</template>
