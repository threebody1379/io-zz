<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { Button, Card, Form } from 'ant-design-vue';

/**
 * 列表页查询卡片（与表格卡片分离）
 * @description 查询条件默认只展示两行，超过两行时自动提供「更多 / 收起」；
 * 查询、重置由使用方通过 search / reset 事件处理，条件项直接写在默认插槽里。
 */
interface QueryCardProps {
  /** Form.Item 的 name 对应的数据对象 */
  model?: object;
  /** 收起时展示的条件行数，默认 2 行 */
  visibleRows?: number;
}

const props = withDefaults(defineProps<QueryCardProps>(), {
  model: () => ({}),
  visibleRows: 2,
});
const emit = defineEmits<{ reset: []; search: [] }>();

/** Form 的 model 保持为使用方传入的响应式对象 */
const formModel = computed(
  () => (props.model ?? {}) as Record<string, unknown>,
);

const fieldsRef = ref<HTMLElement | null>(null);
const collapsedHeight = ref(76);
const expanded = ref(false);
const hasMore = ref(false);
let observer: ResizeObserver | undefined;

/** 按实际行高算出两行高度，并判断条件是否超过两行 */
function measure() {
  const el = fieldsRef.value;
  if (!el) return;
  const rowGap = Number.parseFloat(getComputedStyle(el).rowGap) || 0;
  const firstItem = el.firstElementChild as HTMLElement | null;
  // 控件行高固定 32px，测量为 0（如非浏览器环境）时按最小行高兜底
  const rowHeight = Math.max(firstItem?.getBoundingClientRect().height ?? 0, 32) + rowGap;
  const height = Math.max(rowHeight, rowHeight * props.visibleRows - rowGap);
  collapsedHeight.value = height;
  hasMore.value = el.scrollHeight > height + 1;
}

onMounted(() => {
  measure();
  if (typeof ResizeObserver !== 'undefined' && fieldsRef.value) {
    observer = new ResizeObserver(measure);
    observer.observe(fieldsRef.value);
  }
});

onBeforeUnmount(() => {
  observer?.disconnect();
});
</script>

<template>
  <Card class="mb-6">
    <div v-if="$slots.tip" class="mb-3">
      <slot name="tip"></slot>
    </div>
    <Form class="query-form" layout="inline" :model="formModel">
      <div
        ref="fieldsRef"
        class="query-fields"
        :class="{ 'query-fields--collapsed': !expanded }"
        :style="expanded ? undefined : { maxHeight: `${collapsedHeight}px` }"
      >
        <slot></slot>
      </div>
      <div class="mt-3 flex flex-wrap items-center justify-end gap-2">
        <Button type="primary" @click="emit('search')">
          <template #icon>
            <IconifyIcon icon="lucide:search" />
          </template>
          查询
        </Button>
        <Button @click="emit('reset')">
          <template #icon>
            <IconifyIcon icon="lucide:refresh-cw" />
          </template>
          重置
        </Button>
        <Button v-if="hasMore" type="link" @click="expanded = !expanded">
          {{ expanded ? '收起' : '更多' }}
        </Button>
      </div>
    </Form>
  </Card>
</template>

<style scoped>
.query-form {
  display: block;
}

/* 条件项按字段自身宽度排布，行宽不够时自动换行 */
.query-fields {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 16px;
  align-items: flex-start;
  width: 100%;
}

.query-fields--collapsed {
  overflow: hidden;
}

.query-fields :deep(.ant-form-item) {
  min-width: 0;
  margin: 0;
}

.query-fields :deep(.ant-form-item-label) {
  flex: 0 0 auto;
}

.query-fields :deep(.ant-form-item-control) {
  flex: 1;
  min-width: 0;
}

/* 控件宽度由页面字段自带的宽度类决定，仅在未声明宽度时兜底 */
.query-fields :deep(.ant-input),
.query-fields :deep(.ant-input-number),
.query-fields :deep(.ant-select),
.query-fields :deep(.ant-picker),
.query-fields :deep(.ant-tree-select) {
  min-width: 96px;
}
</style>
