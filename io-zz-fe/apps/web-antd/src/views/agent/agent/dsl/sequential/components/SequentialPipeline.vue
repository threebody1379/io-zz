<script setup lang="ts">
import type { AgentDslDTO } from '#/api';

import { computed, onMounted } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { Button, Tooltip } from 'ant-design-vue';

import { useAgentList } from '../../composables/useAgentList';

/**
 * 顺序执行（SEQUENTIAL）子智能体流程图
 * @description 把 subAgentCodes 渲染成「开始 → 步骤 1 → 步骤 2 → … → 输出结果」的纵向链路，
 * 每个节点用渐变色图标 + 流动脉冲连线表现「依次执行」的时序关系。
 * - 只读（详情）：纯展示；
 * - 可编辑（表单）：节点右侧提供上移/下移/移除操作，由父级改写 subAgentCodes。
 */

const props = withDefaults(
  defineProps<{
    /** 子智能体编码列表（按执行顺序） */
    codes: string[];
    /** 是否开启排序/移除操作 */
    editable?: boolean;
    /** 标题，传空字符串隐藏头部 */
    title?: string;
    /** 上游结果传递方式（SequentialConfig.passResultMode），用于在链路顶部标注 */
    passMode?: string;
    /** INSTRUCTION 模式下的注入模板（SequentialConfig.passResultTemplate） */
    passTemplate?: string;
    /**
     * 是否以最后一个子智能体作为输出（SequentialConfig.outputLast）
     * @description 开启时输出结果为末位子智能体的输出（outputAgentCode 取其 code），图上标注输出节点
     */
    outputLast?: boolean;
  }>(),
  {
    editable: false,
    title: '执行流程',
    passMode: '',
    passTemplate: '',
    outputLast: false,
  },
);

/** 结果传递方式 → 链路顶部标签文案（NONE 不展示） */
const passModeLabel = computed(() => {
  switch (props.passMode) {
    case 'INCLUDE_CONTENTS': {
      return '透传上下文';
    }
    case 'INSTRUCTION': {
      return '指令注入';
    }
    default: {
      return '';
    }
  }
});

const emit = defineEmits<{
  /** 上移/下移：将 from 位置节点移动到 to 位置 */
  move: [from: number, to: number];
  /** 移除指定子智能体 */
  remove: [code: string];
}>();

const { agentOf, load } = useAgentList();

onMounted(load);

interface StepView {
  agent?: AgentDslDTO;
  code: string;
  /** 图标缺省时取名称首字符 */
  initial: string;
  name: string;
}

const steps = computed<StepView[]>(() =>
  (props.codes ?? []).map((code) => {
    const agent = agentOf(code);
    const name = agent?.name ?? code;
    return {
      agent,
      code,
      initial: name.slice(0, 1).toUpperCase(),
      name,
    };
  }),
);

/** 每个步骤一个色相，形成沿流程推进的色彩梯度 */
function hueOf(index: number): string {
  return `${205 + index * 18}`;
}

/** 末位子智能体是否为输出节点（outputLast 关闭时输出节点不明确） */
const lastIsOutput = computed(() => props.outputLast && steps.value.length > 0);

/** 末位子智能体名称，用于标注输出节点 */
const outputName = computed(() => {
  const last = steps.value[steps.value.length - 1];
  return lastIsOutput.value ? (last?.name ?? '') : '';
});

function moveUp(index: number) {
  emit('move', index, index - 1);
}

function moveDown(index: number) {
  emit('move', index, index + 1);
}
</script>

<template>
  <div class="seq-flow">
    <!-- 头部：标题 + 结果传递方式 + 输出节点 + 步骤数 -->
    <div v-if="title" class="seq-flow__head">
      <span class="flex items-center gap-1.5 text-xs font-medium">
        <IconifyIcon class="text-primary" icon="lucide:workflow" />
        {{ title }}
        <span v-if="editable" class="font-normal text-muted-foreground">
          从上到下依次执行
        </span>
      </span>
      <span class="flex items-center gap-1.5">
        <span
          v-if="passModeLabel"
          class="seq-flow__pass"
          :title="`结果传递方式：${passModeLabel}`"
        >
          <IconifyIcon icon="lucide:share-2" />
          {{ passModeLabel }}
        </span>
        <span
          v-if="lastIsOutput"
          class="seq-flow__output"
          :title="`输出节点：末位子智能体 ${outputName}`"
        >
          <IconifyIcon icon="lucide:flag" />
          末位输出
        </span>
        <span v-if="steps.length" class="seq-flow__count">
          {{ steps.length }} 个步骤
        </span>
      </span>
    </div>

    <!-- 空态 -->
    <div v-if="!steps.length" class="seq-flow__empty">
      <span class="seq-flow__empty-icon">
        <IconifyIcon icon="lucide:git-commit-vertical" />
      </span>
      <span class="seq-flow__empty-title">暂未配置子智能体</span>
      <span class="seq-flow__empty-tip">选择后将按顺序依次执行</span>
    </div>

    <!-- 链路：开始 → 步骤… → 输出结果 -->
    <div v-else class="seq-flow__body">
      <div class="seq-step seq-step--terminal">
        <span class="seq-step__icon seq-step__icon--sm">
          <span class="seq-step__avatar seq-step__avatar--start">
            <IconifyIcon icon="lucide:play" />
          </span>
        </span>
        <span class="seq-step__terminal-text">开始</span>
      </div>

      <template v-for="(step, index) in steps" :key="step.code">
        <div
          class="seq-link"
          :style="{
            '--from': hueOf(index),
            '--to': hueOf(index + 1),
            '--i': index,
          }"
        >
          <span class="seq-link__line"></span>
          <span class="seq-link__pulse"></span>
        </div>

        <div class="seq-step" :style="{ '--hue': hueOf(index), '--i': index }">
          <span class="seq-step__icon">
            <span class="seq-step__avatar">
              <img v-if="step.agent?.avatar" :src="step.agent.avatar" alt="" />
              <template v-else>{{ step.initial }}</template>
            </span>
            <span class="seq-step__ring"></span>
            <span class="seq-step__index">{{ index + 1 }}</span>
          </span>

          <span class="seq-step__meta">
            <span class="seq-step__name" :title="step.name">{{
              step.name
            }}</span>
            <span class="seq-step__desc" :title="step.code">
              {{ step.agent?.description || step.code }}
            </span>
          </span>

          <span v-if="editable" class="seq-step__actions">
            <Tooltip title="上移">
              <Button
                :disabled="index === 0"
                size="small"
                type="text"
                @click="moveUp(index)"
              >
                <IconifyIcon icon="lucide:chevron-up" />
              </Button>
            </Tooltip>
            <Tooltip title="下移">
              <Button
                :disabled="index === steps.length - 1"
                size="small"
                type="text"
                @click="moveDown(index)"
              >
                <IconifyIcon icon="lucide:chevron-down" />
              </Button>
            </Tooltip>
            <Tooltip title="移除">
              <Button
                danger
                size="small"
                type="text"
                @click="emit('remove', step.code)"
              >
                <IconifyIcon icon="lucide:x" />
              </Button>
            </Tooltip>
          </span>
        </div>
      </template>

      <div
        class="seq-link"
        :style="{
          '--from': hueOf(steps.length - 1),
          '--to': '150',
          '--i': steps.length - 1,
        }"
      >
        <span class="seq-link__line"></span>
        <span class="seq-link__pulse"></span>
      </div>

      <div class="seq-step seq-step--terminal">
        <span class="seq-step__icon seq-step__icon--sm">
          <span
            class="seq-step__avatar seq-step__avatar--end"
            :class="{ 'is-dim': !lastIsOutput }"
          >
            <IconifyIcon icon="lucide:flag" />
          </span>
        </span>
        <span class="seq-step__terminal-text">
          输出结果
          <template v-if="lastIsOutput">
            <span class="seq-step__terminal-hint">· 末位子智能体</span>
            <span class="seq-step__terminal-name">{{ outputName }}</span>
          </template>
          <span v-else class="seq-step__terminal-hint">· 未指定输出智能体</span>
        </span>
      </div>
    </div>

    <!-- INSTRUCTION 模式：展示注入模板（{output} 占位上一个 Agent 的输出） -->
    <div
      v-if="passModeLabel === '指令注入' && passTemplate"
      class="seq-flow__template"
    >
      <span class="seq-flow__template-label">注入模板</span>
      <code class="seq-flow__template-code">{{ passTemplate }}</code>
    </div>
  </div>
</template>

<style scoped>
.seq-flow {
  --avatar: 40px;
  --rail: 8px;

  padding: 12px 14px 14px;
  background:
    radial-gradient(
      120% 120% at 0% 0%,
      hsl(var(--primary) / 8%),
      transparent 55%
    ),
    hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-radius: 12px;
}

.seq-flow__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.seq-flow__count {
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(var(--primary));
  background: hsl(var(--primary) / 10%);
  border-radius: 999px;
}

.seq-flow__pass {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  color: hsl(265deg 75% 58%);
  background: hsl(265deg 80% 96%);
  border: 1px solid hsl(265deg 70% 88%);
  border-radius: 999px;
}

.seq-flow__output {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  color: hsl(155deg 55% 34%);
  background: hsl(150deg 60% 95%);
  border: 1px solid hsl(150deg 45% 82%);
  border-radius: 999px;
}

.seq-flow__template {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: baseline;
  padding: 8px 10px;
  margin-top: 10px;
  background: hsl(var(--muted) / 50%);
  border: 1px dashed hsl(var(--border));
  border-radius: 8px;
}

.seq-flow__template-label {
  font-size: 11px;
  font-weight: 500;
  color: hsl(var(--muted-foreground));
}

.seq-flow__template-code {
  font-size: 12px;
  color: hsl(var(--foreground));
  overflow-wrap: break-word;
  white-space: pre-wrap;
}

.seq-flow__empty {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  padding: 18px 0 20px;
  text-align: center;
  border: 1px dashed hsl(var(--border));
  border-radius: 10px;
}

.seq-flow__empty-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  margin-bottom: 4px;
  font-size: 18px;
  color: hsl(var(--primary));
  background: hsl(var(--primary) / 12%);
  border-radius: 999px;
}

.seq-flow__empty-title {
  font-size: 13px;
  color: hsl(var(--foreground));
}

.seq-flow__empty-tip {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.seq-flow__body {
  display: flex;
  flex-direction: column;
}

/* ===== 步骤节点 ===== */

.seq-step {
  position: relative;
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 6px 8px;
  border-radius: 10px;
  transition:
    background-color 0.2s ease,
    transform 0.2s ease;
  animation: seqp-node-in 0.4s ease both;
  animation-delay: calc(var(--i, 0) * 80ms);
}

.seq-step:hover {
  background: hsl(var(--muted) / 60%);
}

.seq-step__icon {
  position: relative;
  display: block;
  flex: none;
  width: var(--avatar);
  height: var(--avatar);
}

.seq-step__icon--sm {
  width: 28px;
  height: 28px;
}

.seq-step__avatar {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  overflow: hidden;
  font-size: 15px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(
    135deg,
    hsl(var(--hue, 212) 90% 62%),
    hsl(calc(var(--hue, 212) + 40) 88% 46%)
  );
  border-radius: 999px;
  box-shadow: 0 6px 14px -6px hsl(var(--hue, 212) 90% 45% / 70%);
}

.seq-step__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.seq-step__avatar--start {
  font-size: 13px;
  background: linear-gradient(135deg, hsl(var(--primary)), hsl(252deg 88% 46%));
  box-shadow: 0 6px 14px -6px hsl(var(--primary) / 70%);
}

.seq-step__avatar--end {
  font-size: 13px;
  background: linear-gradient(135deg, hsl(150deg 58% 48%), hsl(170deg 62% 38%));
  box-shadow: 0 6px 14px -6px hsl(155deg 70% 40% / 60%);
}

/* 向外扩散的脉冲：沿流程依次点亮 */
.seq-step__ring {
  position: absolute;
  inset: 0;
  border: 2px solid hsl(var(--hue, 212) 90% 58%);
  border-radius: 999px;
  opacity: 0;
  animation: seqp-ring 2.8s ease-out infinite;
  animation-delay: calc(var(--i, 0) * 240ms);
}

.seq-step__index {
  position: absolute;
  right: -2px;
  bottom: -2px;
  z-index: 1;
  display: grid;
  place-items: center;
  width: 16px;
  height: 16px;
  font-size: 10px;
  font-weight: 700;
  color: #fff;
  background: hsl(var(--hue, 212) 85% 48%);
  border: 2px solid hsl(var(--card));
  border-radius: 999px;
}

.seq-step__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.seq-step__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 13px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.seq-step__desc {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  white-space: nowrap;
}

.seq-step__actions {
  display: flex;
  gap: 2px;
  align-items: center;
  margin-left: auto;
  opacity: 0.65;
  transition: opacity 0.2s ease;
}

.seq-step:hover .seq-step__actions {
  opacity: 1;
}

.seq-step--terminal {
  padding: 4px 8px;
}

.seq-step__terminal-text {
  font-size: 12px;
  color: hsl(var(--muted-foreground));
}

/* 输出节点未指定（outputLast 关闭）时弱化终点图标 */
.seq-step__avatar--end.is-dim {
  background: linear-gradient(135deg, hsl(220deg 12% 70%), hsl(220deg 12% 58%));
  box-shadow: none;
}

.seq-step__terminal-hint {
  color: hsl(var(--muted-foreground) / 80%);
}

.seq-step__terminal-name {
  padding: 0 6px;
  font-size: 11px;
  font-weight: 500;
  color: hsl(155deg 55% 34%);
  background: hsl(150deg 60% 95%);
  border-radius: 999px;
}

/* ===== 连接线 ===== */

.seq-link {
  position: relative;
  width: 2px;
  height: 22px;
  margin-left: calc(var(--rail) + var(--avatar) / 2 - 1px);
}

.seq-link__line {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    to bottom,
    hsl(var(--from, 212) 85% 60% / 45%),
    hsl(var(--to, 212) 85% 55% / 45%)
  );
  border-radius: 999px;
}

/* 沿线流动的光点，表现“依次传递” */
.seq-link__pulse {
  position: absolute;
  top: 0;
  left: 50%;
  width: 6px;
  height: 6px;
  margin-left: -3px;
  background: hsl(var(--to, 212) 90% 52%);
  border-radius: 999px;
  box-shadow: 0 0 6px 1px hsl(var(--to, 212) 90% 52% / 70%);
  animation: seqp-travel 1.8s ease-in-out infinite;
  animation-delay: calc(var(--i, 0) * 260ms);
}

@keyframes seqp-node-in {
  from {
    opacity: 0;
    transform: translateX(-8px);
  }

  to {
    opacity: 1;
    transform: translateX(0);
  }
}

@keyframes seqp-ring {
  0% {
    opacity: 0.75;
    transform: scale(1);
  }

  60%,
  100% {
    opacity: 0;
    transform: scale(1.5);
  }
}

@keyframes seqp-travel {
  0% {
    top: -3px;
    opacity: 0;
    transform: scale(0.5);
  }

  20% {
    opacity: 1;
    transform: scale(1);
  }

  80% {
    opacity: 1;
    transform: scale(1);
  }

  100% {
    top: calc(100% - 3px);
    opacity: 0;
    transform: scale(0.5);
  }
}

@media (prefers-reduced-motion: reduce) {
  .seq-step,
  .seq-step__ring,
  .seq-link__pulse {
    animation: none;
  }

  .seq-step__ring {
    opacity: 0;
  }
}
</style>
