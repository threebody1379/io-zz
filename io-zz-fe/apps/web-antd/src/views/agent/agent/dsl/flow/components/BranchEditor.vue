<script setup lang="ts">
import { computed, onMounted } from 'vue';

import { Button, Input, Select, Segmented } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../../composables/useAgentList';
import {
  MATCHER_META,
  MATCHER_OPTIONS,
  createEmptyBranch,
  validateBranch,
  type BranchFormItem,
} from '../composables/flowSchema';

defineOptions({ name: 'BranchEditor' });

const props = withDefaults(
  defineProps<{
    /** 当前分支（直接复用父级 reactive 对象，字段双向绑定） */
    branch: BranchFormItem;
    /** 在同级列表中的序号（用于展示优先级与排序） */
    index: number;
    /** 嵌套层级，0 为顶层分支 */
    depth?: number;
    /** 同级总数，用于判断是否可上/下移 */
    total?: number;
    /** 智能体下拉选项（由父级统一提供，确保与默认智能体下拉同源） */
    agentOptions?: { label: string; value: string }[];
  }>(),
  { depth: 0, total: 1, agentOptions: () => [] },
);

const emit = defineEmits<{
  remove: [];
  'move-up': [];
  'move-down': [];
}>();

const { agents, load } = useAgentList();

/** 确保智能体列表已加载（单例去重，幂等） */
onMounted(load);

/** 智能体下拉（优先用父级下发的同源选项，回落到本地计算） */
const agentOptions = computed<{ label: string; value: string }[]>(() =>
  props.agentOptions && props.agentOptions.length > 0
    ? props.agentOptions
    : agents.value.map((item) => ({
        label: `${item.name ?? item.code ?? '-'}（${item.type ?? '未知'}）`,
        value: item.code ?? '',
      })),
);

/** 子智能体编码 → 自身 description，供 LLM 能力描述占位提示 */
function descriptionOf(code?: string): string | undefined {
  if (!code) {
    return undefined;
  }
  return agents.value.find((item) => item.code === code)?.description;
}

const meta = computed(() => MATCHER_META[props.branch.matcher]);
const isContainer = computed(() => props.branch.children.length > 0);
const errors = computed(() => validateBranch(props.branch));
const hasError = computed(() => errors.value.length > 0);

function addChild() {
  props.branch.children.push(createEmptyBranch());
}

function removeChild(idx: number) {
  props.branch.children.splice(idx, 1);
}

function moveChild(idx: number, dir: -1 | 1) {
  const target = idx + dir;
  if (target < 0 || target >= props.branch.children.length) {
    return;
  }
  const arr = props.branch.children;
  [arr[idx], arr[target]] = [arr[target], arr[idx]];
}
</script>

<template>
  <div
    class="branch-card"
    :class="{ 'branch-card--error': hasError }"
    :style="{ '--hue': meta.hue }"
  >
    <!-- 头部：优先级 + 匹配器 + 操作 -->
    <div class="branch-card__head">
      <span class="branch-card__priority" :title="`优先级 ${index + 1}`">
        #{{ index + 1 }}
      </span>

      <span
        class="branch-card__matcher-tag"
        :title="meta.desc"
      >
        <IconifyIcon :icon="meta.icon" />
        {{ meta.label }}
      </span>

      <span v-if="isContainer" class="branch-card__container-tag">
        <IconifyIcon icon="lucide:folder-tree" />
        路由容器
      </span>

      <span class="branch-card__spacer" />

      <IconifyIcon
        class="branch-card__action"
        :class="{ 'branch-card__action--disabled': index === 0 }"
        icon="lucide:arrow-up"
        title="上移（提升优先级）"
        @click="index > 0 && emit('move-up')"
      />
      <IconifyIcon
        class="branch-card__action"
        :class="{ 'branch-card__action--disabled': index >= total - 1 }"
        icon="lucide:arrow-down"
        title="下移（降低优先级）"
        @click="index < total - 1 && emit('move-down')"
      />
      <IconifyIcon
        class="branch-card__action branch-card__action--danger"
        icon="lucide:trash-2"
        title="删除分支"
        @click="emit('remove')"
      />
    </div>

    <!-- 匹配器切换 -->
    <div class="branch-card__matcher">
      <Segmented
        v-model:value="branch.matcher"
        :options="MATCHER_OPTIONS"
        size="small"
      />
      <span class="branch-card__matcher-desc">{{ meta.desc }}</span>
    </div>

    <!-- 目标智能体（容器时作为子分支均未命中的兜底） -->
    <div class="branch-card__row">
      <span class="branch-card__label">
        {{ isContainer ? '兜底智能体' : '目标智能体' }}
      </span>
      <Select
        v-model:value="branch.agentCode"
        :options="agentOptions"
        allow-clear
        class="branch-card__control"
        placeholder="选择路由目标智能体"
        show-search
        :filter-option="
          (input: string, option: any) =>
            String(option?.label ?? '')
              .toLowerCase()
              .includes(input.toLowerCase())
        "
      />
    </div>

    <!-- 匹配器专属条件 -->
    <div v-if="branch.matcher === 'KEYWORD'" class="branch-card__row">
      <span class="branch-card__label">命中关键字</span>
      <Select
        v-model:value="branch.keywords"
        mode="tags"
        :token-separators="[',', '，', ' ']"
        class="branch-card__control"
        placeholder="输入关键字后回车添加，可多个（任一命中即路由）"
      />
    </div>

    <div v-else-if="branch.matcher === 'EXPRESSION'" class="branch-card__row">
      <span class="branch-card__label">匹配表达式</span>
      <Input.TextArea
        v-model:value="branch.expression"
        class="branch-card__control branch-card__expr"
        :auto-size="{ minRows: 2, maxRows: 5 }"
        placeholder="Spring EL，可用变量 input（本次输入文本），如 input.contains('退款')"
      />
    </div>

    <div v-else class="branch-card__row">
      <span class="branch-card__label">能力描述</span>
      <Input.TextArea
        v-model:value="branch.capability"
        class="branch-card__control"
        :auto-size="{ minRows: 2, maxRows: 5 }"
        :placeholder="
          descriptionOf(branch.agentCode)
            ? `向路由模型说明该分支适合处理的场景，留空则用：${descriptionOf(
                branch.agentCode,
              )}`
            : '向路由模型说明该分支适合处理的场景（留空使用子智能体自身描述）'
        "
      />
    </div>

    <!-- 内联校验提示 -->
    <div v-if="hasError" class="branch-card__errors">
      <IconifyIcon icon="lucide:alert-circle" />
      <span>{{ errors[0] }}</span>
    </div>

    <!-- 子分支（嵌套条件） -->
    <div v-if="branch.children.length" class="branch-card__children">
      <div class="branch-card__children-label">
        <IconifyIcon icon="lucide:git-branch" />
        子分支（命中本容器后二次分流）
      </div>
      <BranchEditor
        v-for="(child, childIdx) in branch.children"
        :key="child.__id"
        :branch="child"
        :depth="depth + 1"
        :index="childIdx"
        :total="branch.children.length"
        @remove="removeChild(childIdx)"
        @move-up="moveChild(childIdx, -1)"
        @move-down="moveChild(childIdx, 1)"
      />
      <Button
        block
        class="branch-card__add-child"
        size="small"
        type="dashed"
        @click="addChild"
      >
        <IconifyIcon icon="lucide:plus" />
        添加子分支
      </Button>
    </div>

    <Button
      v-else
      block
      class="branch-card__add-child"
      size="small"
      type="dashed"
      @click="addChild"
    >
      <IconifyIcon icon="lucide:folder-plus" />
      作为路由容器添加子分支
    </Button>
  </div>
</template>

<style scoped>
.branch-card {
  position: relative;
  padding: 10px 12px;
  background: hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-left: 3px solid hsl(var(--hue, 200) 70% 55%);
  border-radius: 10px;
  transition:
    border-color 0.2s ease,
    box-shadow 0.2s ease;
}

.branch-card--error {
  border-color: hsl(0deg 75% 65%);
  box-shadow: 0 0 0 2px hsl(0deg 75% 65% / 14%);
}

.branch-card__head {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  margin-bottom: 8px;
}

.branch-card__priority {
  padding: 1px 7px;
  font-size: 11px;
  font-weight: 600;
  color: hsl(var(--hue, 200) 65% 38%);
  background: hsl(var(--hue, 200) 80% 95%);
  border: 1px solid hsl(var(--hue, 200) 65% 84%);
  border-radius: 999px;
}

.branch-card__matcher-tag {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  color: #fff;
  background: linear-gradient(
    135deg,
    hsl(var(--hue, 200) 78% 56%),
    hsl(calc(var(--hue, 200) + 18) 72% 46%)
  );
  border-radius: 999px;
}

.branch-card__container-tag {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  color: hsl(215deg 60% 42%);
  background: hsl(215deg 90% 96%);
  border: 1px dashed hsl(215deg 65% 82%);
  border-radius: 999px;
}

.branch-card__spacer {
  flex: 1 1 auto;
}

.branch-card__action {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  font-size: 14px;
  color: hsl(var(--muted-foreground));
  cursor: pointer;
  border-radius: 6px;
  transition:
    background-color 0.15s ease,
    color 0.15s ease;
}

.branch-card__action:hover {
  color: hsl(var(--foreground));
  background: hsl(var(--muted));
}

.branch-card__action--disabled {
  opacity: 0.3;
  cursor: not-allowed;
}

.branch-card__action--danger:hover {
  color: hsl(0deg 72% 51%);
  background: hsl(0deg 80% 96%);
}

.branch-card__matcher {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 8px;
}

.branch-card__matcher-desc {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.branch-card__row {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  margin-bottom: 8px;
}

.branch-card__label {
  flex: none;
  width: 76px;
  padding-top: 5px;
  font-size: 12px;
  color: hsl(var(--muted-foreground));
}

.branch-card__control {
  flex: 1 1 auto;
}

.branch-card__expr :deep(textarea) {
  font-family:
    ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 12px;
}

.branch-card__errors {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  margin-bottom: 8px;
  font-size: 11px;
  color: hsl(0deg 70% 48%);
}

.branch-card__children {
  padding: 8px;
  margin-top: 4px;
  background: hsl(var(--muted) / 45%);
  border: 1px dashed hsl(var(--border));
  border-radius: 8px;
}

.branch-card__children > .branch-card {
  margin-bottom: 8px;
}

.branch-card__children-label {
  display: flex;
  gap: 4px;
  align-items: center;
  margin-bottom: 8px;
  font-size: 11px;
  font-weight: 500;
  color: hsl(var(--muted-foreground));
}

.branch-card__add-child {
  margin-top: 2px;
}
</style>
