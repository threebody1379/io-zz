<script setup lang="ts">
import type { AgentDslDTO } from '#/api';

import { computed, onMounted } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../../composables/useAgentList';

/**
 * LLM 路由（LLM_ROUTING）流程图
 * @description 把 subAgents（code + 可选 capability）渲染成「用户请求 → LLM 路由判断 →
 * 候选子智能体（每个带路由能力描述）」；配置了 fallbackAgent 时展示兜底分支。
 * capability 覆盖子智能体自身 description，仅影响路由展示（后端语义）。
 */

interface RoutingSubAgentInput {
  capability?: string;
  code: string;
}

const props = withDefaults(
  defineProps<{
    /** 候选子智能体（含可选的路由能力描述覆盖） */
    subAgents?: RoutingSubAgentInput[];
    /** 兜底智能体编码（无匹配时执行） */
    fallbackAgent?: string;
    /** 路由指令（非空时顶部展示提示条） */
    instruction?: string;
    /** 标题，传空字符串隐藏头部 */
    title?: string;
  }>(),
  {
    subAgents: () => [],
    fallbackAgent: '',
    instruction: '',
    title: '路由流程',
  },
);

const { agentOf, load } = useAgentList();

onMounted(load);

interface CandidateView {
  agent?: AgentDslDTO;
  /** 路由能力描述：配置则取之，否则回退子智能体自身 description */
  capability?: string;
  /** 是否显式配置了 capability（覆盖子智能体自身 description） */
  capabilitySet: boolean;
  code: string;
  initial: string;
  name: string;
}

/** 候选智能体视图（过滤空 code） */
const candidates = computed<CandidateView[]>(() =>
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

const fallbackAgent = computed(() => agentOf(props.fallbackAgent));

/** 每个候选一个色相，形成路由候选的色带 */
function hueOf(index: number): string {
  return `${196 + index * 30}`;
}
</script>

<template>
  <div class="route-flow">
    <!-- 头部：标题 + 候选数 + 兜底 -->
    <div v-if="title" class="route-flow__head">
      <span class="flex items-center gap-1.5 text-xs font-medium">
        <IconifyIcon class="text-primary" icon="lucide:route" />
        {{ title }}
        <span class="font-normal text-muted-foreground"
          >由 LLM 选择最合适的一个</span
        >
      </span>
      <span class="flex flex-wrap items-center gap-1.5">
        <span v-if="candidates.length" class="route-flow__count">
          {{ candidates.length }} 个候选
        </span>
        <span
          v-if="fallbackAgent"
          class="route-chip route-chip--fallback"
          :title="`兜底智能体：${fallbackAgent.name ?? props.fallbackAgent}`"
        >
          <IconifyIcon icon="lucide:shield" />
          {{ fallbackAgent.name ?? props.fallbackAgent }}
        </span>
      </span>
    </div>

    <!-- 路由指令提示条 -->
    <div v-if="instruction" class="route-flow__instruction">
      <span class="flex items-center gap-1 text-xs font-medium text-amber-700">
        <IconifyIcon icon="lucide:megaphone" />
        路由指令
      </span>
      <p class="mt-1 text-xs leading-relaxed text-muted-foreground">
        {{ instruction }}
      </p>
    </div>

    <!-- 空态 -->
    <div v-if="!candidates.length" class="route-flow__empty">
      <span class="route-flow__empty-icon">
        <IconifyIcon icon="lucide:route" />
      </span>
      <span class="route-flow__empty-title">暂未配置候选子智能体</span>
      <span class="route-flow__empty-tip"
        >添加后由 LLM 按输入路由到最合适的专家</span
      >
    </div>

    <div v-else class="route-flow__body">
      <!-- 用户请求 -->
      <div class="route-node route-node--input">
        <span class="route-node__badge route-node__badge--input">
          <IconifyIcon icon="lucide:message-circle" />
        </span>
        <span class="route-node__text">用户请求</span>
      </div>

      <div class="route-link">
        <span class="route-link__line"></span>
        <span class="route-link__pulse"></span>
      </div>

      <!-- 路由决策节点 -->
      <div class="route-node route-node--decision">
        <span class="route-node__badge route-node__badge--decision">
          <IconifyIcon icon="lucide:git-fork" />
        </span>
        <span class="route-node__text">LLM 路由判断</span>
        <span class="route-node__hint">按能力与指令选择候选</span>
      </div>

      <div class="route-fork">
        <span class="route-fork__bar"></span>
      </div>

      <!-- 候选子智能体 -->
      <div class="route-candidates">
        <div
          v-for="(candidate, index) in candidates"
          :key="candidate.code"
          class="route-candidate"
          :style="{ '--hue': hueOf(index), '--i': index }"
        >
          <span class="route-candidate__avatar">
            <img
              v-if="candidate.agent?.avatar"
              :src="candidate.agent.avatar"
              alt=""
            />
            <template v-else>{{ candidate.initial }}</template>
          </span>
          <span class="route-candidate__meta">
            <span class="route-candidate__name" :title="candidate.name">
              {{ candidate.name }}
            </span>
            <span
              v-if="candidate.capability"
              class="route-candidate__capability"
              :title="candidate.capability"
            >
              {{ candidate.capability }}
            </span>
            <span
              v-else
              class="route-candidate__capability route-candidate__capability--muted"
            >
              使用子智能体自身描述
            </span>
          </span>
          <span
            v-if="candidate.capabilitySet"
            class="route-candidate__override"
            title="此处能力描述覆盖了子智能体自身 description"
          >
            已覆盖
          </span>
        </div>
      </div>

      <!-- 兜底智能体 -->
      <template v-if="fallbackAgent">
        <div class="route-fork route-fork--fallback">
          <span class="route-fork__bar route-fork__bar--fallback"></span>
        </div>

        <div class="route-node route-node--fallback">
          <span class="route-node__badge route-node__badge--fallback">
            <IconifyIcon icon="lucide:shield" />
          </span>
          <span class="route-node__meta">
            <span class="route-node__name">
              {{ fallbackAgent.name ?? props.fallbackAgent }}
            </span>
            <span class="route-node__desc">{{
              fallbackAgent?.description
            }}</span>
          </span>
          <span class="route-node__tag">兜底</span>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.route-flow {
  --avatar: 34px;

  padding: 12px 14px 14px;
  background:
    radial-gradient(
      120% 120% at 100% 0%,
      hsl(196deg 90% 50% / 8%),
      transparent 55%
    ),
    hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-radius: 12px;
}

.route-flow__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.route-flow__count {
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(196deg 75% 38%);
  background: hsl(196deg 85% 95%);
  border: 1px solid hsl(196deg 70% 84%);
  border-radius: 999px;
}

.route-chip {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  border-radius: 999px;
}

.route-chip--fallback {
  color: hsl(28deg 80% 40%);
  background: hsl(35deg 90% 95%);
  border: 1px solid hsl(35deg 80% 85%);
}

.route-flow__instruction {
  padding: 8px 10px;
  margin-bottom: 10px;
  background: hsl(45deg 95% 96%);
  border: 1px dashed hsl(40deg 85% 82%);
  border-radius: 8px;
}

.route-flow__empty {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  padding: 18px 0 20px;
  text-align: center;
  border: 1px dashed hsl(var(--border));
  border-radius: 10px;
}

.route-flow__empty-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  margin-bottom: 4px;
  font-size: 18px;
  color: hsl(196deg 80% 48%);
  background: hsl(196deg 85% 94%);
  border-radius: 999px;
}

.route-flow__empty-title {
  font-size: 13px;
  color: hsl(var(--foreground));
}

.route-flow__empty-tip {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.route-flow__body {
  display: flex;
  flex-direction: column;
}

/* ===== 节点 ===== */

.route-node {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 8px;
}

.route-node__badge {
  display: grid;
  flex: none;
  place-items: center;
  width: 26px;
  height: 26px;
  font-size: 13px;
  color: #fff;
  border-radius: 999px;
}

.route-node__badge--input {
  background: linear-gradient(135deg, hsl(220deg 14% 60%), hsl(220deg 14% 46%));
  box-shadow: 0 6px 14px -6px hsl(220deg 14% 50% / 60%);
}

.route-node__badge--decision {
  background: linear-gradient(135deg, hsl(196deg 90% 52%), hsl(212deg 88% 46%));
  box-shadow: 0 6px 14px -6px hsl(200deg 85% 50% / 70%);
}

.route-node__badge--fallback {
  background: linear-gradient(135deg, hsl(35deg 90% 55%), hsl(28deg 85% 46%));
  box-shadow: 0 6px 14px -6px hsl(32deg 85% 50% / 60%);
}

.route-node__text {
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
}

.route-node__hint {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.route-node--decision {
  position: relative;
}

.route-node--fallback {
  padding: 6px 8px;
  background: hsl(35deg 90% 98%);
  border: 1px solid hsl(35deg 75% 88%);
  border-radius: 10px;
}

.route-node__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.route-node__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.route-node__desc {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  white-space: nowrap;
}

.route-node__tag {
  flex: none;
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(28deg 80% 42%);
  background: hsl(35deg 90% 95%);
  border-radius: 999px;
}

/* ===== 连线 ===== */

.route-link {
  position: relative;
  width: 2px;
  height: 20px;
  margin-left: 20px;
}

.route-link__line {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    to bottom,
    hsl(220deg 14% 55% / 55%),
    hsl(200deg 85% 50% / 55%)
  );
  border-radius: 999px;
}

.route-link__pulse {
  position: absolute;
  top: 0;
  left: 50%;
  width: 6px;
  height: 6px;
  margin-left: -3px;
  background: hsl(200deg 85% 50%);
  border-radius: 999px;
  box-shadow: 0 0 6px 1px hsl(200deg 85% 50% / 70%);
  animation: route-travel 1.8s ease-in-out infinite;
}

.route-fork {
  position: relative;
  height: 14px;
  margin-left: 20px;
}

.route-fork__bar {
  position: absolute;
  inset: 0 auto 0 0;
  width: 2px;
  background: linear-gradient(
    to bottom,
    hsl(200deg 85% 50% / 55%),
    hsl(var(--primary) / 12%)
  );
  border-radius: 999px;
}

.route-fork__bar--fallback {
  background: linear-gradient(
    to bottom,
    hsl(var(--primary) / 12%),
    hsl(32deg 85% 50% / 55%)
  );
}

/* ===== 候选子智能体 ===== */

.route-candidates {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  padding: 4px 0 4px 6px;
}

.route-candidate {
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
  animation: route-in 0.4s ease both;
  animation-delay: calc(var(--i, 0) * 70ms);
}

.route-candidate:hover {
  background: hsl(var(--muted) / 80%);
  border-color: hsl(var(--hue, 196) 80% 60% / 55%);
}

.route-candidate__avatar {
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
    hsl(var(--hue, 196) 90% 60%),
    hsl(calc(var(--hue, 196) + 30) 86% 46%)
  );
  border-radius: 999px;
}

.route-candidate__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.route-candidate__meta {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
}

.route-candidate__name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.route-candidate__capability {
  display: -webkit-box;
  overflow: hidden;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  line-clamp: 2;
}

.route-candidate__capability--muted {
  font-style: italic;
  opacity: 0.75;
}

.route-candidate__override {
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

@keyframes route-travel {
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

@keyframes route-in {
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
  .route-candidate,
  .route-link__pulse {
    animation: none;
  }
}
</style>
