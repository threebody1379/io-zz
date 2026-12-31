<script setup lang="ts">
/**
 * 只读流程图入口
 * @description 按简易流程模型渲染「发起人 → 节点串 → 流程结束」：
 * 发起人/结束为固定头尾节点，中间为可分支的节点串（见 flow-diagram-node.vue）。
 */
import type { SimpleFlowModel } from '#/views/flow/template/template/design/simple/model';

import { IconifyIcon } from '@vben/icons';

import FlowDiagramNode from './flow-diagram-node.vue';

defineProps<{
  /** 简易流程模型（由模板 bpmnXml 还原） */
  model: SimpleFlowModel;
  /** 用户ID → 姓名（抄送人等节点展示姓名，缺省回退 ID） */
  names?: Map<string, string>;
}>();
</script>

<template>
  <div class="flex flex-col items-center pb-2">
    <!-- 发起人（固定头节点） -->
    <div
      class="flex items-center gap-2 rounded-full border border-border bg-white px-4 py-1.5 text-sm font-medium shadow-sm"
    >
      <IconifyIcon class="text-primary" icon="lucide:user" />
      发起人
    </div>

    <div class="h-6 w-px bg-border"></div>

    <!-- 节点串（无节点时直接连接结束） -->
    <FlowDiagramNode
      v-if="model.nodes.length > 0"
      :names="names"
      :nodes="model.nodes"
    />

    <div v-if="model.nodes.length > 0" class="h-6 w-px bg-border"></div>

    <!-- 流程结束（固定尾节点） -->
    <div
      class="flex items-center gap-2 rounded-full border border-dashed border-border px-4 py-1.5 text-sm text-muted-foreground"
    >
      <IconifyIcon icon="lucide:flag" />
      流程结束
    </div>
  </div>
</template>
