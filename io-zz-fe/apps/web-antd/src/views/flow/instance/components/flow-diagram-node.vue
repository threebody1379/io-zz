<script setup lang="ts">
/**
 * 只读流程节点串（递归组件）
 * @description 按简易流程模型（SimpleFlowNode[]）渲染节点串：顺序节点卡片垂直排列，
 * 条件/并行节点展开为并列分支列，分支内递归渲染子节点串；
 * 视觉与设计器（wflow 节点串）保持一致，仅展示不可编辑。
 */
import type { SimpleFlowNode } from '#/views/flow/template/template/design/simple/model';

import { IconifyIcon } from '@vben/icons';

import { nodeSummary } from '#/views/flow/template/template/design/simple/model';

const props = defineProps<{
  /** 用户ID → 姓名（抄送人展示姓名，缺省回退 ID） */
  names?: Map<string, string>;
  /** 节点串（顶层模型 nodes 或分支内 nodes） */
  nodes?: SimpleFlowNode[];
}>();

/** 节点类型 → 图标与底色 */
const NODE_STYLE: Record<SimpleFlowNode['type'], { bg: string; icon: string }> = {
  approval: { bg: 'bg-blue-50 text-blue-500', icon: 'lucide:user' },
  cc: { bg: 'bg-green-50 text-green-500', icon: 'lucide:send' },
  condition: { bg: 'bg-orange-50 text-orange-500', icon: 'lucide:git-branch' },
  delay: { bg: 'bg-sky-50 text-sky-500', icon: 'lucide:timer' },
  parallel: { bg: 'bg-violet-50 text-violet-500', icon: 'lucide:git-fork' },
};

/** 节点样式（未知类型回退审批样式） */
function styleOf(node: SimpleFlowNode) {
  return NODE_STYLE[node.type] ?? NODE_STYLE.approval;
}

/** 抄送人摘要：ID 串反查姓名（未反查到回退 ID，空配置提示未设置） */
function ccSummary(node: SimpleFlowNode) {
  const ids = (node.ccUsers ?? '')
    .split(',')
    .map((id) => id.trim())
    .filter(Boolean);
  if (ids.length === 0) {
    return '未设置抄送人';
  }
  return `抄送: ${ids.map((id) => props.names?.get(id) ?? id).join('、')}`;
}

/** 节点摘要（抄送人展示姓名，其余沿用通用摘要） */
function summaryOf(node: SimpleFlowNode) {
  return node.type === 'cc' ? ccSummary(node) : nodeSummary(node);
}
</script>

<template>
  <div class="flex flex-col items-center">
    <template v-for="(node, index) in nodes ?? []" :key="node.id">
      <!-- 节点卡片 -->
      <div
        class="w-72 rounded-lg border border-border bg-white p-3 shadow-sm transition-shadow hover:shadow-md"
      >
        <div class="flex items-center gap-3">
          <div
            class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg"
            :class="styleOf(node).bg"
          >
            <IconifyIcon :icon="styleOf(node).icon" class="text-lg" />
          </div>
          <div class="min-w-0 flex-1">
            <div class="text-sm font-medium">{{ node.name }}</div>
            <div class="mt-0.5 truncate text-xs text-muted-foreground">
              {{ summaryOf(node) }}
            </div>
          </div>
        </div>
      </div>

      <!-- 分支（条件/并行）：并列分支列，分支内递归渲染子节点串 -->
      <div
        v-if="(node.branches ?? []).length > 0"
        class="flex w-full items-start justify-center gap-3 pt-3"
      >
        <div
          v-for="branch in node.branches"
          :key="branch.id"
          class="flex-1 rounded-md border border-dashed border-border bg-white/60 p-2"
        >
          <div class="mb-2 text-center text-xs font-medium text-muted-foreground">
            {{ branch.name }}
            <span v-if="branch.expression" class="font-normal">
              （{{ branch.expression }}）
            </span>
          </div>
          <FlowDiagramNode :names="names" :nodes="branch.nodes" />
        </div>
      </div>

      <!-- 连接线（节点之间；末节点由入口组件连接「流程结束」） -->
      <div v-if="index < (nodes ?? []).length - 1" class="h-6 w-px bg-border"></div>
    </template>
  </div>
</template>
