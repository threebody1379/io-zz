<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Button, Form, Input, Select } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../composables/useAgentList';
import ModelConfigPanel from '../components/ModelConfigPanel.vue';
import BranchEditor from './components/BranchEditor.vue';
import FlowPipeline from './components/FlowPipeline.vue';
import {
  createEmptyBranch,
  firstBranchError,
  hasLlmMatcher,
  normalizeBranches,
  toBranchConfig,
  type BranchFormItem,
} from './composables/flowSchema';

/**
 * 工作流（FLOW）类型配置表单：FlowConfig
 * 字段：branches(List<Branch>，顺序即判定优先级) + defaultAgentCode（默认分支）
 * + credentialCode / modelCode（LLM 语义分支用）+ instruction（追加路由指令）。
 * Branch：agentCode（路由键/容器兜底）+ matcher（命中方式）+ matcher 专属条件 + children（嵌套子分支）。
 * 下方用 FlowPipeline 实时可视化路由链；含 LLM 分支时才要求配置凭证/模型。
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
const modelRef = ref<InstanceType<typeof ModelConfigPanel>>();
const form = reactive<{
  branches: BranchFormItem[];
  defaultAgentCode?: string;
  instruction: string;
}>({
  branches: [],
  defaultAgentCode: undefined,
  instruction: '',
});

const { agents, load } = useAgentList();

/** 智能体下拉（名称 + 类型） */
const agentOptions = computed(() =>
  agents.value.map((item) => ({
    label: `${item.name ?? item.code ?? '-'}（${item.type ?? '未知'}）`,
    value: item.code ?? '',
  })),
);

/** 是否含 LLM 语义分支：决定凭证/模型是否必填 */
const modelRequired = computed(() => hasLlmMatcher(form.branches));

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    form.branches = normalizeBranches(cfg.branches);
    form.defaultAgentCode = (cfg.defaultAgentCode as string) || undefined;
    form.instruction = (cfg.instruction as string) ?? '';
  },
  { immediate: true },
);

onMounted(load);

/** 新增顶层分支 */
function addBranch() {
  form.branches.push(createEmptyBranch());
}

/** 移除顶层分支 */
function removeBranch(index: number) {
  form.branches.splice(index, 1);
}

/** 调整顶层分支顺序（影响优先级） */
function moveBranch(index: number, dir: -1 | 1) {
  const target = index + dir;
  if (target < 0 || target >= form.branches.length) {
    return;
  }
  [form.branches[index], form.branches[target]] = [
    form.branches[target],
    form.branches[index],
  ];
}

/** 分支列表校验：递归收集首个错误 */
function branchesValidator(_rule: RuleObject, value: BranchFormItem[]) {
  if (!Array.isArray(value) || value.length === 0) {
    return Promise.resolve();
  }
  const err = firstBranchError(value);
  return err ? Promise.reject(new Error(err)) : Promise.resolve();
}

/** 实时预览：表单分支 → 后端形态，喂给可视化组件 */
const previewBranches = computed(() =>
  form.branches.map((b) => toBranchConfig(b)),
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
  const config: Record<string, unknown> = {};
  const branches = form.branches
    .map((b) => toBranchConfig(b))
    .filter(
      (b) =>
        Boolean(b.agentCode) ||
        Boolean(b.keywords) ||
        Boolean(b.expression) ||
        Boolean(b.capability) ||
        Boolean(b.children),
    );
  if (branches.length > 0) {
    config.branches = branches;
  }
  // 恒下发（含空串）：编辑时清空自定义指令必须显式传空，否则旧值无法清除
  config.instruction = form.instruction.trim();
  if (form.defaultAgentCode) {
    config.defaultAgentCode = form.defaultAgentCode;
  }
  const modelConfig = modelRef.value?.getConfig() ?? null;
  if (modelConfig) {
    Object.assign(config, modelConfig);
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
    <!-- 条件分支（顺序即判定优先级） -->
    <Form.Item
      label="条件分支"
      name="branches"
      :rules="[{ validator: branchesValidator }]"
      extra="按列表顺序依次判定（靠前者优先级更高）；任一分支命中即路由到其目标智能体；分支可嵌套子分支做二次分流"
    >
      <div class="space-y-2">
        <BranchEditor
          v-for="(item, index) in form.branches"
          :key="item.__id"
          :branch="item"
          :index="index"
          :total="form.branches.length"
          :agent-options="agentOptions"
          @remove="removeBranch(index)"
          @move-up="moveBranch(index, -1)"
          @move-down="moveBranch(index, 1)"
        />

        <Button block type="dashed" @click="addBranch">
          <IconifyIcon icon="lucide:plus" />
          添加分支
        </Button>
      </div>
    </Form.Item>

    <!-- 默认智能体 -->
    <Form.Item
      label="默认智能体"
      name="defaultAgentCode"
      extra="未命中任何分支时执行的智能体；留空则未命中时直接结束"
    >
      <Select
        v-model:value="form.defaultAgentCode"
        allow-clear
        :options="agentOptions"
        placeholder="留空则未命中直接结束"
        show-search
        :filter-option="
          (input: string, option: any) =>
            String(option?.label ?? '')
              .toLowerCase()
              .includes(input.toLowerCase())
        "
      />
    </Form.Item>

    <!-- 路由指令 -->
    <Form.Item
      label="路由指令"
      name="instruction"
      extra="追加到 LLM 路由提示词之后的路由指令（仅在含 LLM 语义分支时生效）"
    >
      <Input.TextArea
        v-model:value="form.instruction"
        :auto-size="{ minRows: 3, maxRows: 8 }"
        placeholder="如 优先把售前咨询路由到售前助手，售后问题路由到工单助手"
      />
    </Form.Item>

    <!-- 凭证 / 模型：含 LLM 分支时必填 -->
    <ModelConfigPanel
      ref="modelRef"
      :config="props.config"
      :required="modelRequired"
      :show-system-prompt="false"
    />
  </Form>

  <!-- 路由流程可视化：与上方表单双向联动，实时反映分支、匹配器与兜底 -->
  <FlowPipeline
    class="mt-3"
    :branches="previewBranches"
    :default-agent-code="form.defaultAgentCode"
    :instruction="form.instruction"
    title="条件分支路由（Flow）"
  />
</template>
