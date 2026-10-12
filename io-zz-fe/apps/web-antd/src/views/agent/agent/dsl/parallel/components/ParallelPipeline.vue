<script setup lang="ts">
import type { AgentDslDTO } from '#/api';

import { computed, onMounted } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../../composables/useAgentList';

/**
 * 并行执行（PARALLEL）流程图
 * @description 把 subAgentCodes 渲染成「并行分发 → N 路分支同时执行 → 结果合并 → 输出结果」：
 * - 分支以卡片网格铺开，同一色相梯度 + 依次入场动画，表现「同时触发」
 * - 配置了 mergeAgentCode 时，在合并之后追加「合并智能体」节点
 *   （后端据此拼成 SequentialAgent，最终输出取该智能体）
 */

const props = withDefaults(
  defineProps<{
    /** 子智能体编码列表（并行执行） */
    codes: string[];
    /** 最大并发数（空表示不限制） */
    maxConcurrency?: number;
    /** 合并智能体编码（为空表示直接返回并行体） */
    mergeAgentCode?: string;
    /** 结果合并策略（MergeStrategy） */
    mergeStrategy?: string;
    /** 标题，传空字符串隐藏头部 */
    title?: string;
  }>(),
  {
    maxConcurrency: undefined,
    mergeAgentCode: '',
    mergeStrategy: '',
    title: '执行流程',
  },
);

/** 合并策略 → 文案 */
const MERGE_STRATEGY_LABEL: Record<string, string> = {
  CONCATENATION: '文本拼接',
  DEFAULT: '默认合并',
  LIST: '列表合并',
};

const mergeLabel = computed(
  () => MERGE_STRATEGY_LABEL[props.mergeStrategy ?? ''] ?? '',
);

/** 并发提示：未配置表示不限制 */
const concurrencyLabel = computed(() =>
  props.maxConcurrency ? `并发 ≤ ${props.maxConcurrency}` : '并发不限',
);

const { agentOf, load } = useAgentList();

onMounted(load);

interface BranchView {
  agent?: AgentDslDTO;
  code: string;
  /** 头像缺省时取名称首字符 */
  initial: string;
  name: string;
}

/** 并行分支视图 */
const branches = computed<BranchView[]>(() =>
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

const mergeAgent = computed(() => agentOf(props.mergeAgentCode));
const mergeName = computed(
  () => mergeAgent.value?.name ?? props.mergeAgentCode,
);

/** 每个分支一个色相，铺开成并行色带 */
function hueOf(index: number): string {
  return `${205 + index * 26}`;
}
</script>

<template>
  <div class="par-flow">
    <!-- 头部：标题 + 合并策略 + 并发 + 分支数 -->
    <div v-if="title" class="par-flow__head">
      <span class="flex items-center gap-1.5 text-xs font-medium">
        <IconifyIcon class="text-primary" icon="lucide:git-fork" />
        {{ title }}
        <span class="font-normal text-muted-foreground">
          以下智能体同时执行
        </span>
      </span>
      <span class="flex flex-wrap items-center gap-1.5">
        <span
          v-if="mergeLabel"
          class="par-chip par-chip--merge"
          :title="`结果合并策略：${mergeLabel}`"
        >
          <IconifyIcon icon="lucide:combine" />
          {{ mergeLabel }}
        </span>
        <span
          class="par-chip par-chip--concurrency"
          :title="`最大并发数：${maxConcurrency ?? '不限制'}`"
        >
          <IconifyIcon icon="lucide:gauge" />
          {{ concurrencyLabel }}
        </span>
        <span v-if="branches.length" class="par-flow__count">
          {{ branches.length }} 路
        </span>
      </span>
    </div>

    <!-- 空态 -->
    <div v-if="!branches.length" class="par-flow__empty">
      <span class="par-flow__empty-icon">
        <IconifyIcon icon="lucide:git-fork" />
      </span>
      <span class="par-flow__empty-title">暂未配置子智能体</span>
      <span class="par-flow__empty-tip">选择后将同时并行执行</span>
    </div>

    <div v-else class="par-flow__body">
      <!-- 并行分发 -->
      <div class="par-node">
        <span class="par-node__badge par-node__badge--start">
          <IconifyIcon icon="lucide:git-fork" />
        </span>
        <span class="par-node__text">并行分发</span>
        <span class="par-node__hint">
          同时触发 {{ branches.length }} 个子智能体
        </span>
      </div>

      <div class="par-fork">
        <span class="par-fork__bar"></span>
      </div>

      <!-- 分支网格 -->
      <div class="par-branches">
        <div
          v-for="(branch, index) in branches"
          :key="branch.code"
          class="par-branch"
          :style="{ '--hue': hueOf(index), '--i': index }"
        >
          <span class="par-branch__avatar">
            <img
              v-if="branch.agent?.avatar"
              :src="branch.agent.avatar"
              alt=""
            />
            <template v-else>{{ branch.initial }}</template>
          </span>
          <span class="par-branch__meta">
            <span class="par-branch__name" :title="branch.name">
              {{ branch.name }}
            </span>
            <span class="par-branch__desc" :title="branch.code">
              {{ branch.agent?.description || branch.code }}
            </span>
          </span>
          <span class="par-branch__index">{{ index + 1 }}</span>
        </div>
      </div>

      <div class="par-fork">
        <span class="par-fork__bar par-fork__bar--collect"></span>
      </div>

      <!-- 结果合并 -->
      <div class="par-node">
        <span class="par-node__badge par-node__badge--merge">
          <IconifyIcon icon="lucide:combine" />
        </span>
        <span class="par-node__text">结果合并</span>
        <span class="par-node__hint">{{ mergeLabel || '默认策略' }}</span>
      </div>

      <!-- 合并智能体（配置后追加，后端拼成 SequentialAgent） -->
      <template v-if="mergeAgentCode">
        <div class="par-link">
          <span class="par-link__line"></span>
          <span class="par-link__pulse"></span>
        </div>

        <div class="par-node par-node--agent">
          <span class="par-node__avatar">
            <img v-if="mergeAgent?.avatar" :src="mergeAgent.avatar" alt="" />
            <template v-else>{{
              mergeName.slice(0, 1).toUpperCase()
            }}</template>
          </span>
          <span class="par-node__meta">
            <span class="par-node__name" :title="mergeName">
              {{ mergeName }}
            </span>
            <span class="par-node__desc" :title="mergeAgentCode">
              {{ mergeAgent?.description || mergeAgentCode }}
            </span>
          </span>
          <span class="par-node__tag">合并智能体</span>
        </div>
      </template>

      <div class="par-link">
        <span class="par-link__line par-link__line--end"></span>
        <span class="par-link__pulse par-link__pulse--end"></span>
      </div>

      <div class="par-node">
        <span class="par-node__badge par-node__badge--end">
          <IconifyIcon icon="lucide:flag" />
        </span>
        <span class="par-node__text">输出结果</span>
        <span class="par-node__hint">
          {{
            mergeAgentCode ? '最终输出为合并智能体的结果' : '并行结果直接输出'
          }}
        </span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.par-flow {
  --avatar: 34px;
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

.par-flow__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.par-flow__count {
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(var(--primary));
  background: hsl(var(--primary) / 10%);
  border-radius: 999px;
}

.par-chip {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  border-radius: 999px;
}

.par-chip--merge {
  color: hsl(265deg 75% 58%);
  background: hsl(265deg 80% 96%);
  border: 1px solid hsl(265deg 70% 88%);
}

.par-chip--concurrency {
  color: hsl(28deg 80% 42%);
  background: hsl(35deg 90% 95%);
  border: 1px solid hsl(35deg 80% 85%);
}

.par-flow__empty {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  padding: 18px 0 20px;
  text-align: center;
  border: 1px dashed hsl(var(--border));
  border-radius: 10px;
}

.par-flow__empty-icon {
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

.par-flow__empty-title {
  font-size: 13px;
  color: hsl(var(--foreground));
}

.par-flow__empty-tip {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.par-flow__body {
  display: flex;
  flex-direction: column;
}

/* ===== 分发 / 汇聚 / 输出节点 ===== */

.par-node {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 8px;
}

.par-node__badge {
  display: grid;
  flex: none;
  place-items: center;
  width: 26px;
  height: 26px;
  font-size: 13px;
  color: #fff;
  border-radius: 999px;
}

.par-node__badge--start {
  background: linear-gradient(135deg, hsl(var(--primary)), hsl(252deg 88% 46%));
  box-shadow: 0 6px 14px -6px hsl(var(--primary) / 70%);
}

.par-node__badge--merge {
  background: linear-gradient(135deg, hsl(265deg 85% 62%), hsl(285deg 80% 50%));
  box-shadow: 0 6px 14px -6px hsl(275deg 80% 50% / 70%);
}

.par-node__badge--end {
  background: linear-gradient(135deg, hsl(150deg 58% 48%), hsl(170deg 62% 38%));
  box-shadow: 0 6px 14px -6px hsl(155deg 70% 40% / 60%);
}

.par-node__text {
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
}

.par-node__hint {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

/* ===== 并行分支 ===== */

.par-branches {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  padding: 4px 0 4px 6px;
}

.par-branch {
  position: relative;
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 6px 8px;
  background: hsl(var(--muted) / 45%);
  border: 1px solid hsl(var(--border));
  border-radius: 10px;
  transition:
    background-color 0.2s ease,
    border-color 0.2s ease;
  animation: parp-branch-in 0.4s ease both;
  animation-delay: calc(var(--i, 0) * 70ms);
}

.par-branch:hover {
  background: hsl(var(--muted) / 80%);
  border-color: hsl(var(--hue, 212) 85% 62% / 55%);
}

.par-branch__avatar {
  display: grid;
  flex: none;
  place-items: center;
  width: var(--avatar);
  height: var(--avatar);
  overflow: hidden;
  font-size: 13px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(
    135deg,
    hsl(var(--hue, 212) 90% 62%),
    hsl(calc(var(--hue, 212) + 40) 88% 46%)
  );
  border-radius: 999px;
}

.par-branch__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.par-branch__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.par-branch__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.par-branch__desc {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  white-space: nowrap;
}

.par-branch__index {
  position: absolute;
  top: -5px;
  right: -5px;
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

/* ===== 分叉 / 汇聚连线 ===== */

.par-fork {
  position: relative;
  height: 14px;
  margin-left: calc(var(--rail) + 12px);
}

.par-fork__bar {
  position: absolute;
  inset: 0 auto 0 0;
  width: 2px;
  background: linear-gradient(
    to bottom,
    hsl(var(--primary) / 55%),
    hsl(var(--primary) / 12%)
  );
  border-radius: 999px;
}

.par-fork__bar--collect {
  background: linear-gradient(
    to bottom,
    hsl(var(--primary) / 12%),
    hsl(265deg 80% 60% / 55%)
  );
}

/* ===== 合并智能体与输出之间的连线 ===== */

.par-link {
  position: relative;
  width: 2px;
  height: 20px;
  margin-left: calc(var(--rail) + 13px);
}

.par-link__line {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    to bottom,
    hsl(265deg 80% 60% / 55%),
    hsl(265deg 80% 55% / 40%)
  );
  border-radius: 999px;
}

.par-link__line--end {
  background: linear-gradient(
    to bottom,
    hsl(265deg 80% 55% / 40%),
    hsl(155deg 60% 45% / 55%)
  );
}

.par-link__pulse {
  position: absolute;
  top: 0;
  left: 50%;
  width: 6px;
  height: 6px;
  margin-left: -3px;
  background: hsl(265deg 85% 55%);
  border-radius: 999px;
  box-shadow: 0 0 6px 1px hsl(265deg 85% 55% / 70%);
  animation: parp-travel 1.8s ease-in-out infinite;
}

.par-link__pulse--end {
  background: hsl(155deg 62% 45%);
  box-shadow: 0 0 6px 1px hsl(155deg 62% 45% / 70%);
}

/* ===== 合并智能体节点 ===== */

.par-node--agent {
  padding: 6px 8px;
  background: hsl(265deg 90% 98%);
  border: 1px solid hsl(265deg 70% 88%);
  border-radius: 10px;
}

.par-node__avatar {
  display: grid;
  flex: none;
  place-items: center;
  width: 30px;
  height: 30px;
  overflow: hidden;
  font-size: 13px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, hsl(265deg 85% 62%), hsl(285deg 80% 50%));
  border-radius: 999px;
}

.par-node__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.par-node__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.par-node__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.par-node__desc {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  white-space: nowrap;
}

.par-node__tag {
  flex: none;
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(265deg 75% 58%);
  background: hsl(265deg 85% 96%);
  border-radius: 999px;
}

@keyframes parp-branch-in {
  from {
    opacity: 0;
    transform: translateY(-6px);
  }

  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes parp-travel {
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
  .par-branch,
  .par-link__pulse {
    animation: none;
  }
}
</style>
