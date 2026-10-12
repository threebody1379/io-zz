<script setup lang="ts">
import type { AgentDslDTO } from '#/api';

import { computed, onMounted } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../../composables/useAgentList';

/**
 * Supervisor（主管多智能体）调度流程图
 * @description 把 subAgents（code + 可选能力描述）渲染为
 * 「用户任务 → 主管智能体决策 → 分派子智能体 → 结果回传 → 继续分派 / FINISH 结束」的循环链路；
 * 主管智能体由框架用当前智能体的模型与提示词自动构建（无需配置 mainAgentCode）。
 * capability 覆盖子智能体自身 description，仅用于主管分派提示词（后端语义）。
 */

interface SupervisorSubAgentInput {
  capability?: string;
  code: string;
}

const props = withDefaults(
  defineProps<{
    /** 被主管调度的子智能体（含可选能力描述覆盖） */
    subAgents?: SupervisorSubAgentInput[];
    /** 标题，传空字符串隐藏头部 */
    title?: string;
  }>(),
  {
    subAgents: () => [],
    title: '主管调度流程',
  },
);

const { agentOf, load } = useAgentList();

onMounted(load);

interface WorkerView {
  agent?: AgentDslDTO;
  /** 能力描述：配置则取之，否则回退子智能体自身 description */
  capability?: string;
  /** 是否显式配置了 capability（覆盖子智能体自身 description） */
  capabilitySet: boolean;
  code: string;
  initial: string;
  name: string;
}

/** 子智能体视图（过滤空 code） */
const workers = computed<WorkerView[]>(() =>
  (props.subAgents ?? [])
    .filter((item) => item && item.code)
    .map((item) => {
      const agent = agentOf(item.code);
      const name = agent?.name ?? item.code;
      const trimmed = item.capability?.trim();
      const capabilitySet = !!trimmed;
      const capability = trimmed || agent?.description || undefined;
      return {
        agent,
        capability,
        capabilitySet,
        code: item.code,
        initial: name.slice(0, 1).toUpperCase(),
        name,
      };
    }),
);

/** 每个子智能体一个色相，形成环状色带 */
function hueOf(index: number): string {
  return `${252 + index * 26}`;
}
</script>

<template>
  <div class="sv-flow">
    <!-- 头部：标题 + 自动构建主管 + 子智能体数 -->
    <div v-if="title" class="sv-flow__head">
      <span class="flex items-center gap-1.5 text-xs font-medium">
        <IconifyIcon class="text-primary" icon="lucide:network" />
        {{ title }}
        <span class="font-normal text-muted-foreground"
          >主管决策 · 循环分派</span
        >
      </span>
      <span class="flex flex-wrap items-center gap-1.5">
        <span
          class="sv-chip sv-chip--auto"
          title="主管由框架用当前智能体的模型与提示词自动构建"
        >
          <IconifyIcon icon="lucide:sparkles" />
          自动构建主管
        </span>
        <span v-if="workers.length" class="sv-chip sv-chip--count">
          {{ workers.length }} 个子智能体
        </span>
      </span>
    </div>

    <!-- 空态 -->
    <div v-if="!workers.length" class="sv-flow__empty">
      <span class="sv-flow__empty-icon">
        <IconifyIcon icon="lucide:network" />
      </span>
      <span class="sv-flow__empty-title">暂未配置被调度的子智能体</span>
      <span class="sv-flow__empty-tip"
        >添加后由主管智能体按能力描述分派任务</span
      >
    </div>

    <div v-else class="sv-flow__body">
      <!-- 用户任务 -->
      <div class="sv-node sv-node--input">
        <span class="sv-node__badge sv-node__badge--input">
          <IconifyIcon icon="lucide:message-circle" />
        </span>
        <span class="sv-node__text">用户任务</span>
      </div>

      <div class="sv-link">
        <span class="sv-link__line"></span>
        <span class="sv-link__pulse"></span>
      </div>

      <!-- 主管智能体（框架自动构建） -->
      <div class="sv-node sv-node--main sv-node--main-auto">
        <span class="sv-node__badge sv-node__badge--main">
          <IconifyIcon icon="lucide:brain-circuit" />
        </span>
        <span class="sv-node__meta">
          <span class="sv-node__name">主管智能体（自动构建）</span>
          <span class="sv-node__desc">
            使用当前智能体的模型与系统提示词自动生成
          </span>
        </span>
        <span class="sv-node__tag">决策 · 分派</span>
      </div>

      <div class="sv-fork">
        <span class="sv-fork__bar"></span>
        <span class="sv-fork__label">分派任务</span>
      </div>

      <!-- 子智能体 -->
      <div class="sv-workers">
        <div
          v-for="(worker, index) in workers"
          :key="worker.code"
          class="sv-worker"
          :style="{ '--hue': hueOf(index), '--i': index }"
        >
          <span class="sv-worker__avatar">
            <img v-if="worker.agent?.avatar" :src="worker.agent.avatar" alt="" />
            <template v-else>{{ worker.initial }}</template>
          </span>
          <span class="sv-worker__meta">
            <span class="sv-worker__name" :title="worker.name">
              {{ worker.name }}
            </span>
            <span
              v-if="worker.capability"
              class="sv-worker__capability"
              :title="worker.capability"
            >
              {{ worker.capability }}
            </span>
            <span v-else class="sv-worker__capability sv-worker__capability--muted">
              使用子智能体自身描述
            </span>
          </span>
          <span
            v-if="worker.capabilitySet"
            class="sv-worker__override"
            title="此处能力描述覆盖了子智能体自身 description"
          >
            已覆盖
          </span>
        </div>
      </div>

      <!-- 回传主管 · 循环结束 -->
      <div class="sv-loop">
        <span class="sv-loop__line"></span>
        <span class="sv-loop__text">
          <IconifyIcon icon="lucide:refresh-cw" />
          结果回传主管：继续分派 或 输出
          <code>["FINISH"]</code> 结束
        </span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.sv-flow {
  --avatar: 34px;

  padding: 12px 14px 14px;
  background:
    radial-gradient(
      120% 120% at 100% 0%,
      hsl(258deg 90% 56% / 8%),
      transparent 55%
    ),
    hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-radius: 12px;
}

.sv-flow__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.sv-chip {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  border-radius: 999px;
}

.sv-chip--auto {
  color: hsl(215deg 60% 45%);
  background: hsl(215deg 90% 96%);
  border: 1px dashed hsl(215deg 70% 84%);
}

.sv-chip--count {
  color: hsl(258deg 55% 45%);
  background: hsl(258deg 90% 97%);
  border: 1px solid hsl(258deg 70% 90%);
}

/* ===== 空态 ===== */

.sv-flow__empty {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  padding: 18px 0 20px;
  text-align: center;
  border: 1px dashed hsl(var(--border));
  border-radius: 10px;
}

.sv-flow__empty-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  margin-bottom: 4px;
  font-size: 18px;
  color: hsl(258deg 70% 55%);
  background: hsl(258deg 85% 95%);
  border-radius: 999px;
}

.sv-flow__empty-title {
  font-size: 13px;
  color: hsl(var(--foreground));
}

.sv-flow__empty-tip {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.sv-flow__body {
  display: flex;
  flex-direction: column;
}

/* ===== 节点 ===== */

.sv-node {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 8px;
}

.sv-node__badge {
  display: grid;
  flex: none;
  place-items: center;
  width: 26px;
  height: 26px;
  font-size: 13px;
  color: #fff;
  border-radius: 999px;
}

.sv-node__badge--input {
  background: linear-gradient(135deg, hsl(220deg 14% 60%), hsl(220deg 14% 46%));
  box-shadow: 0 6px 14px -6px hsl(220deg 14% 50% / 60%);
}

.sv-node__badge--main {
  background: linear-gradient(135deg, hsl(262deg 84% 62%), hsl(250deg 78% 50%));
  box-shadow: 0 6px 14px -6px hsl(256deg 80% 55% / 70%);
}

.sv-node__text {
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
}

.sv-node--main {
  padding: 8px 10px;
  background: hsl(258deg 90% 98%);
  border: 1px solid hsl(258deg 70% 90%);
  border-radius: 10px;
}

.sv-node--main-auto {
  background: hsl(215deg 90% 98%);
  border-style: dashed;
  border-color: hsl(215deg 60% 82%);
}

.sv-node__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.sv-node__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 600;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.sv-node__desc {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  white-space: nowrap;
}

.sv-node__tag {
  flex: none;
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(258deg 60% 45%);
  background: hsl(258deg 90% 96%);
  border-radius: 999px;
}

/* ===== 连线 ===== */

.sv-link {
  position: relative;
  width: 2px;
  height: 20px;
  margin-left: 20px;
}

.sv-link__line {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    to bottom,
    hsl(220deg 14% 55% / 55%),
    hsl(258deg 80% 58% / 55%)
  );
  border-radius: 999px;
}

.sv-link__pulse {
  position: absolute;
  top: 0;
  left: 50%;
  width: 6px;
  height: 6px;
  margin-left: -3px;
  background: hsl(258deg 80% 58%);
  border-radius: 999px;
  box-shadow: 0 0 6px 1px hsl(258deg 80% 58% / 70%);
  animation: sv-travel 1.8s ease-in-out infinite;
}

.sv-fork {
  position: relative;
  height: 22px;
  margin-left: 20px;
}

.sv-fork__bar {
  position: absolute;
  inset: 0 auto 0 0;
  width: 2px;
  background: linear-gradient(
    to bottom,
    hsl(258deg 80% 58% / 55%),
    hsl(var(--primary) / 12%)
  );
  border-radius: 999px;
}

.sv-fork__label {
  position: absolute;
  top: 50%;
  left: 10px;
  padding: 0 6px;
  font-size: 10px;
  color: hsl(258deg 55% 48%);
  background: hsl(258deg 90% 97%);
  border-radius: 999px;
  transform: translateY(-50%);
}

/* ===== 子智能体 ===== */

.sv-workers {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  padding: 4px 0 4px 6px;
}

.sv-worker {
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
  animation: sv-in 0.4s ease both;
  animation-delay: calc(var(--i, 0) * 70ms);
}

.sv-worker:hover {
  background: hsl(var(--muted) / 80%);
  border-color: hsl(var(--hue, 258) 80% 60% / 55%);
}

.sv-worker__avatar {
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
    hsl(var(--hue, 258) 84% 62%),
    hsl(calc(var(--hue, 258) + 26) 76% 50%)
  );
  border-radius: 999px;
}

.sv-worker__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.sv-worker__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.sv-worker__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.sv-worker__capability {
  display: -webkit-box;
  overflow: hidden;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  line-clamp: 2;
}

.sv-worker__capability--muted {
  font-style: italic;
  opacity: 0.75;
}

.sv-worker__override {
  position: absolute;
  top: -5px;
  right: -5px;
  padding: 0 5px;
  font-size: 10px;
  font-weight: 600;
  color: hsl(265deg 70% 50%);
  background: hsl(265deg 85% 96%);
  border: 1px solid hsl(265deg 70% 88%);
  border-radius: 999px;
}

/* ===== 回传循环 ===== */

.sv-loop {
  display: flex;
  gap: 6px;
  align-items: center;
  padding: 8px 10px;
  margin: 8px 0 0 6px;
  background: hsl(258deg 90% 98%);
  border: 1px dashed hsl(258deg 70% 88%);
  border-radius: 8px;
}

.sv-loop__line {
  flex: none;
  width: 2px;
  height: 14px;
  margin-left: 6px;
  background: hsl(258deg 80% 58% / 50%);
  border-radius: 999px;
}

.sv-loop__text {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  font-size: 11px;
  color: hsl(258deg 45% 42%);
}

.sv-loop__text code {
  padding: 0 4px;
  font-size: 10px;
  color: hsl(258deg 55% 40%);
  background: hsl(258deg 90% 94%);
  border-radius: 4px;
}

@keyframes sv-travel {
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

@keyframes sv-in {
  from {
    opacity: 0;
    transform: translateY(-6px);
  }

  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .sv-worker,
  .sv-link__pulse {
    animation: none;
  }
}
</style>
