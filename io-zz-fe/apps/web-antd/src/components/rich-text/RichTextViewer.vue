<script setup lang="ts">
import { computed } from 'vue';

import { VbenTiptapPreview } from '@vben/plugins/tiptap';

/**
 * 通用富文本展示组件
 * @description 与 RichTextEditor 配套的只读渲染：内容为空时显示占位文案，否则按富文本样式渲染 HTML。
 * 内容来源为后台富文本编辑结果，展示端不再转义（与 @vben/plugins/tiptap 预览能力保持一致）。
 */
interface Props {
  /** HTML 内容 */
  content?: string;
  /** 内容区最小高度（px） */
  minHeight?: number;
  /** 空内容占位文案 */
  emptyText?: string;
}

const props = withDefaults(defineProps<Props>(), {
  content: '',
  minHeight: 60,
  emptyText: '暂无内容',
});

/** 空内容判定：无文本且无图片即视为空 */
const hasContent = computed(() => {
  const html = props.content ?? '';
  if (!html) {
    return false;
  }
  if (/<img[\s>]/i.test(html)) {
    return true;
  }
  return html.replace(/<[^>]*>/g, '').replace(/&nbsp;/g, '').trim() !== '';
});
</script>

<template>
  <div v-if="!hasContent" class="text-sm text-muted-foreground">
    {{ emptyText }}
  </div>
  <VbenTiptapPreview v-else :content="content" :min-height="minHeight" />
</template>
