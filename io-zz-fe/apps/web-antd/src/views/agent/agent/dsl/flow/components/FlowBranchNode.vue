<script setup lang="ts">
import { computed } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { useAgentList } from '../../composables/useAgentList';
import {
  MATCHER_META,
  type MatcherType,
} from '../composables/flowSchema';

defineOptions({ name: 'FlowBranchNode' });

const props = withDefaults(
  defineProps<{
    /** 后端形态分支（matcher 缺省按 KEYWORD 兼容历史配置） */
    branch: Record<string, unknown>;
    /** 在同级列表中的优先级序号 */
    index: number;
    /** 嵌套层级，0 为顶层分支 */
    depth?: number;
  }>(),
  { depth: 0 },
);

const { agentOf } = useAgentList();

const matcher = computed<MatcherType>(
  () => (props.branch.matcher as MatcherType) ?? 'KEYWORD',
);
const meta = computed(() => MATCHER_META[matcher.value]);
const isContainer = computed(
  () => Array.isArray(props.branch.children) && props.branch.children.length > 0,
);

const keywords = computed<string[]>(() => {
  const raw = props.branch.keywords;
  return Array.isArray(raw)
    ? (raw.filter((k) => typeof k === 'string') as string[])
    : [];
});

const conditionText = computed(() => {
  if (matcher.value === 'KEYWORD') {
    return keywords.value.join(' / ');
  }
  if (matcher.value === 'EXPRESSION') {
    return (props.branch.expression as string) || '';
  }
  // LLM
  const cap = (props.branch.capability as string) || '';
  if (cap.trim()) {
    return cap;
  }
  const agent = agentOf(props.branch.agentCode as string);
  return agent?.description || '使用子智能体自身描述';
});

const target = computed(() => agentOf(props.branch.agentCode as string));
const targetName = computed(() => target.value?.name ?? (props.branch.agentCode as string) ?? '-');
const targetInitial = computed(() => targetName.value.slice(0, 1).toUpperCase());
</script>

<template>
  <div class="fb-node" :style="{ '--hue': meta.hue }">
    <!-- 优先级 + 匹配器标签 -->
    <div class="fb-node__head">
      <span class="fb-node__priority" :title="`优先级 ${index + 1}`">
        #{{ index + 1 }}
      </span>
      <span class="fb-node__matcher" :title="meta.desc">
        <IconifyIcon :icon="meta.icon" />
        {{ meta.label }}
      </span>
      <span v-if="isContainer" class="fb-node__container">
        <IconifyIcon icon="lucide:folder-tree" />
        路由容器
      </span>
    </div>

    <!-- 命中条件（关键字 chips / 表达式 / 能力描述） -->
    <div class="fb-node__condition">
      <template v-if="matcher === 'KEYWORD'">
        <span
          v-for="kw in keywords"
          :key="kw"
          class="fb-node__chip"
        >
          {{ kw }}
        </span>
        <span v-if="!keywords.length" class="fb-node__muted">未配置关键字</span>
      </template>
      <code v-else-if="matcher === 'EXPRESSION'" class="fb-node__expr">{{
        conditionText || '未配置表达式'
      }}</code>
      <span v-else class="fb-node__capability">{{ conditionText }}</span>
    </div>

    <!-- 命中 → 目标智能体 -->
    <div class="fb-node__route">
      <span class="fb-node__arrow">
        <IconifyIcon icon="lucide:arrow-right" />
      </span>
      <span class="fb-node__target">
        <span class="fb-node__avatar">
          <img
            v-if="target?.avatar"
            :src="target.avatar"
            alt=""
          />
          <template v-else>{{ targetInitial }}</template>
        </span>
        <span class="fb-node__target-meta">
          <span class="fb-node__target-name" :title="targetName">{{
            targetName
          }}</span>
          <span v-if="isContainer" class="fb-node__target-tag">子分支未命中兜底</span>
        </span>
      </span>
    </div>

    <!-- 子分支（递归） -->
    <div v-if="isContainer" class="fb-node__children">
      <div class="fb-node__children-line" />
      <FlowBranchNode
        v-for="(child, childIdx) in (branch.children as Record<string, unknown>[])"
        :key="childIdx"
        :branch="child"
        :depth="depth + 1"
        :index="childIdx"
      />
    </div>
  </div>
</template>

<style scoped>
.fb-node {
  padding: 8px 10px;
  background: hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-left: 3px solid hsl(var(--hue, 200) 68% 55%);
  border-radius: 10px;
}

.fb-node__head {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  margin-bottom: 6px;
}

.fb-node__priority {
  padding: 1px 7px;
  font-size: 11px;
  font-weight: 600;
  color: hsl(var(--hue, 200) 65% 38%);
  background: hsl(var(--hue, 200) 80% 95%);
  border: 1px solid hsl(var(--hue, 200) 65% 84%);
  border-radius: 999px;
}

.fb-node__matcher {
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

.fb-node__container {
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

.fb-node__condition {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  align-items: center;
  margin-bottom: 6px;
}

.fb-node__chip {
  padding: 1px 7px;
  font-size: 11px;
  color: hsl(var(--hue, 200) 60% 36%);
  background: hsl(var(--hue, 200) 82% 95%);
  border: 1px solid hsl(var(--hue, 200) 60% 86%);
  border-radius: 999px;
}

.fb-node__expr {
  padding: 1px 7px;
  font-size: 11px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  color: hsl(var(--foreground));
  background: hsl(var(--muted));
  border-radius: 6px;
}

.fb-node__capability {
  font-size: 11px;
  color: hsl(var(--muted-foreground));
}

.fb-node__muted {
  font-size: 11px;
  font-style: italic;
  color: hsl(var(--muted-foreground) / 0.8);
}

.fb-node__route {
  display: flex;
  gap: 6px;
  align-items: center;
}

.fb-node__arrow {
  display: grid;
  flex: none;
  place-items: center;
  width: 22px;
  height: 22px;
  font-size: 13px;
  color: #fff;
  background: linear-gradient(
    135deg,
    hsl(var(--hue, 200) 78% 56%),
    hsl(calc(var(--hue, 200) + 18) 72% 46%)
  );
  border-radius: 999px;
}

.fb-node__target {
  display: flex;
  gap: 7px;
  align-items: center;
  padding: 3px 8px 3px 4px;
  background: hsl(var(--muted) / 55%);
  border: 1px solid hsl(var(--border));
  border-radius: 999px;
}

.fb-node__avatar {
  display: grid;
  flex: none;
  place-items: center;
  width: 24px;
  height: 24px;
  overflow: hidden;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(
    135deg,
    hsl(var(--hue, 200) 80% 58%),
    hsl(calc(var(--hue, 200) + 26) 72% 46%)
  );
  border-radius: 999px;
}

.fb-node__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.fb-node__target-meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.fb-node__target-name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  font-weight: 500;
  color: hsl(var(--foreground));
  white-space: nowrap;
}

.fb-node__target-tag {
  font-size: 10px;
  color: hsl(var(--muted-foreground));
}

.fb-node__children {
  position: relative;
  padding-left: 14px;
  margin-top: 8px;
}

.fb-node__children-line {
  position: absolute;
  top: 0;
  bottom: 12px;
  left: 4px;
  width: 2px;
  background: linear-gradient(
    to bottom,
    hsl(var(--hue, 200) 60% 60% / 50%),
    hsl(var(--border))
  );
  border-radius: 999px;
}

.fb-node__children > .fb-node {
  margin-bottom: 8px;
}
</style>
