<script setup lang="ts">
import { Card } from 'ant-design-vue';

/**
 * 列表页表格卡片（与查询卡片分离）
 * @description 新增、批量删除等表格操作按钮统一放 #actions（表格左上角），
 * 已选数量等右侧信息放 #extra，默认插槽放表格本体。
 */
</script>

<template>
  <Card>
    <div
      v-if="$slots.actions || $slots.extra"
      class="mb-3 flex min-h-8 flex-wrap items-center gap-2"
    >
      <div class="flex flex-wrap items-center gap-2">
        <slot name="actions"></slot>
      </div>
      <div v-if="$slots.extra" class="ml-auto">
        <slot name="extra"></slot>
      </div>
    </div>
    <slot></slot>
  </Card>
</template>
