<script setup lang="ts">
import { computed, onMounted } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../../composables/useAgentList';
import { MATCHER_META, type MatcherType } from '../composables/flowSchema';

import FlowBranchNode from './FlowBranchNode.vue';

/**
 * Flow（工作流）路由可视化
 * @description 把 branches（顺序即判定优先级）渲染为「用户请求 → 按序匹配分支（命中即路由）
 * → 目标智能体」的竖向路由链；容器分支嵌套展示子分支；末尾展示默认分支或「直接结束」。
 */

const props = withDefaults(
  defineProps<{
    /** 后端形态分支列表 */
    branches?: unknown;
    /** 未命中任何分支时的默认智能体编码（为空则直接结束） */
    defaultAgentCode?: string;
    /** 追加到 LLM 路由提示词之后的路由指令 */
    instruction?: string;
    /** 标题，传空字符串隐藏头部 */
    title?: string;
  }>(),
  {
    branches: () => [],
    defaultAgentCode: '',
    instruction: '',
    title: '条件分支路由（Flow）',
  },
);

const { agentOf, load } = useAgentList();

onMounted(load);

const branchList = computed<Record<string, unknown>[]>(() =>
  Array.isArray(props.branches)
    ? (props.branches as Record<string, unknown>[])
    : [],
);

/** 覆盖的匹配器类型集合（用于在头部标注是否含 LLM 语义分支） */
const matcherUsage = computed(() => {
  const set = new Set<MatcherType>();
  const walk = (list: Record<string, unknown>[]) => {
    for (const b of list) {
      set.add((b.matcher as MatcherType) ?? 'KEYWORD');
      if (Array.isArray(b.children)) {
        walk(b.children as Record<string, unknown>[]);
      }
    }
  };
  walk(branchList.value);
  return set;
});

const defaultAgent = computed(() => agentOf(props.defaultAgentCode));

const hasBranches = computed(() => branchList.value.length > 0);
</script>

<template>
  <div class="flow">
    <!-- 头部：标题 + 分支数 + 匹配器类型覆盖 -->
    <div v-if="title" class="flow__head">
      <span class="flex items-center gap-1.5 text-xs font-medium">
        <IconifyIcon class="text-primary" icon="lucide:workflow" />
        {{ title }}
        <span class="font-normal text-muted-foreground">按序匹配 · 命中即路由</span>
      </span>
      <span class="flex flex-wrap items-center gap-1.5">
        <span v-if="hasBranches" class="flow__count">
          {{ branchList.length }} 个分支
        </span>
        <span
          v-for="m in Array.from(matcherUsage)"
          :key="m"
          class="flow__matcher"
          :style="{ '--hue': MATCHER_META[m].hue }"
        >
          <IconifyIcon :icon="MATCHER_META[m].icon" />
          {{ MATCHER_META[m].short }}
        </span>
      </span>
    </div>

    <!-- 路由指令提示条 -->
    <div v-if="instruction" class="flow__instruction">
      <span class="flex items-center gap-1 text-xs font-medium text-amber-700">
        <IconifyIcon icon="lucide:megaphone" />
        路由指令
      </span>
      <p class="mt-1 text-xs leading-relaxed text-muted-foreground">
        {{ instruction }}
      </p>
    </div>

    <!-- 空态 -->
    <div v-if="!hasBranches" class="flow__empty">
      <span class="flow__empty-icon">
        <IconifyIcon icon="lucide:workflow" />
      </span>
      <span class="flow__empty-title">暂未配置条件分支</span>
      <span class="flow__empty-tip">添加分支后按优先级顺序依次判定路由</span>
    </div>

    <div v-else class="flow__body">
      <!-- 用户请求 -->
      <div class="flow__user">
        <span class="flow__user-badge">
          <IconifyIcon icon="lucide:message-circle" />
        </span>
        <span class="flow__user-text">用户请求</span>
        <span class="flow__user-hint">依次判定分支优先级</span>
      </div>

      <div class="flow__rail" />

      <!-- 分支路由链 -->
      <div class="flow__branches">
        <FlowBranchNode
          v-for="(branch, index) in branchList"
          :key="index"
          :branch="branch"
          :index="index"
        />
      </div>

      <div class="flow__rail flow__rail--end" />

      <!-- 默认分支 / 直接结束 -->
      <div class="flow__default" :class="{ 'flow__default--end': !defaultAgent }">
        <span
          class="flow__default-badge"
          :class="{ 'flow__default-badge--end': !defaultAgent }"
        >
          <IconifyIcon :icon="defaultAgent ? 'lucide:flag' : 'lucide:power-off'" />
        </span>
        <span v-if="defaultAgent" class="flow__default-meta">
          <span class="flow__default-name">
            默认 · {{ defaultAgent.name ?? props.defaultAgentCode }}
          </span>
          <span class="flow__default-desc">{{ defaultAgent.description }}</span>
        </span>
        <span v-else class="flow__default-meta">
          <span class="flow__default-name">未命中任何分支 · 直接结束</span>
          <span class="flow__default-desc">未配置默认智能体</span>
        </span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.flow {
  padding: 12px 14px 14px;
  background:
    radial-gradient(
      120% 120% at 100% 0%,
      hsl(200deg 90% 50% / 8%),
      transparent 55%
    ),
    hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-radius: 12px;
}

.flow__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.flow__count {
  padding: 1px 8px;
  font-size: 11px;
  color: hsl(200deg 75% 38%);
  background: hsl(200deg 85% 95%);
  border: 1px solid hsl(200deg 70% 84%);
  border-radius: 999px;
}

.flow__matcher {
  display: inline-flex;
  gap: 3px;
  align-items: center;
  padding: 1px 8px;
  font-size: 11px;
  font-weight: 500;
  color: hsl(var(--hue, 200) 60% 38%);
  background: hsl(var(--hue, 200) 82% 95%);
  border: 1px solid hsl(var(--hue, 200) 60% 86%);
  border-radius: 999px;
}

.flow__instruction {
  padding: 8px 10px;
  margin-bottom: 10px;
  background: hsl(45deg 95% 96%);
  border: 1px dashed hsl(40deg 85% 82%);
  border-radius: 8px;
}

.flow__empty {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: center;
  padding: 18px 0 20px;
  text-align: center;
  border: 1px dashed hsl(var(--border));
  border-radius: 10px;
}

.flow__empty-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  margin-bottom: 4px;
  font-size: 18px;
  color: hsl(200deg 80% 48%);
  background: hsl(200deg 85% 94%);
  border-radius: 999px;
}

.flow__empty-title {
  font-size: 13px;
  color: hsl(var(--foreground));
}

.flow__empty-tip {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.flow__body {
  display: flex;
  flex-direction: column;
}

.flow__user {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 8px;
}

.flow__user-badge {
  display: grid;
  flex: none;
  place-items: center;
  width: 26px;
  height: 26px;
  font-size: 13px;
  color: #fff;
  background: linear-gradient(135deg, hsl(220deg 14% 60%), hsl(220deg 14% 46%));
  border-radius: 999px;
}

.flow__user-text {
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
}

.flow__user-hint {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.flow__rail {
  position: relative;
  width: 2px;
  height: 16px;
  margin-left: 20px;
  background: linear-gradient(
    to bottom,
    hsl(220deg 14% 55% / 55%),
    hsl(200deg 85% 50% / 55%)
  );
  border-radius: 999px;
}

.flow__rail--end {
  background: linear-gradient(
    to bottom,
    hsl(200deg 85% 50% / 55%),
    hsl(28deg 85% 50% / 50%)
  );
}

.flow__branches {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-left: 6px;
}

.flow__default {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 7px 10px;
  background: hsl(28deg 90% 98%);
  border: 1px solid hsl(28deg 75% 88%);
  border-radius: 10px;
}

.flow__default--end {
  background: hsl(var(--muted) / 50%);
  border-style: dashed;
  border-color: hsl(var(--border));
}

.flow__default-badge {
  display: grid;
  flex: none;
  place-items: center;
  width: 26px;
  height: 26px;
  font-size: 13px;
  color: #fff;
  background: linear-gradient(135deg, hsl(35deg 90% 55%), hsl(28deg 85% 46%));
  border-radius: 999px;
}

.flow__default-badge--end {
  background: linear-gradient(135deg, hsl(220deg 14% 60%), hsl(220deg 14% 46%));
}

.flow__default-meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.flow__default-name {
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
}

.flow__default-desc {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11px;
  color: hsl(var(--muted-foreground));
  white-space: nowrap;
}
</style>
