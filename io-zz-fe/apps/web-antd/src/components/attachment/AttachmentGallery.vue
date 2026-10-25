<script setup lang="ts">
import type { GoodsAttachmentDTO } from '#/api';

import { computed } from 'vue';

/**
 * 附件画廊（只读展示）
 * @description 用于 SPU/SKU/Category 详情页展示其附件（goods_attachment）：
 * 图片用缩略图，视频/其它显示名称占位卡。
 */
interface Props {
  items?: GoodsAttachmentDTO[];
}

const props = defineProps<Props>();

const sortedItems = computed(() =>
  [...(props.items ?? [])].sort((a, b) => (a.priority ?? 0) - (b.priority ?? 0)),
);

function isImage(item: GoodsAttachmentDTO) {
  if (item.fileType === 'IMAGE') {
    return true;
  }
  if (item.fileType === 'VIDEO') {
    return false;
  }
  return /\.(png|jpe?g|gif|webp|svg|bmp|avif)$/i.test(item.url ?? '');
}

function open(item: GoodsAttachmentDTO) {
  if (item.url) {
    window.open(item.url, '_blank');
  }
}
</script>

<template>
  <div v-if="sortedItems.length" class="grid grid-cols-3 gap-3 sm:grid-cols-4 md:grid-cols-6">
    <div
      v-for="item in sortedItems"
      :key="item.id"
      class="group relative overflow-hidden rounded border border-border"
    >
      <div class="flex h-24 w-full items-center justify-center bg-muted/30">
        <img
          v-if="isImage(item) && item.url"
          :src="item.url"
          :alt="item.name ?? ''"
          class="h-full w-full object-cover"
        />
        <div
          v-else
          class="flex cursor-pointer flex-col items-center justify-center px-2 text-center text-muted-foreground"
          @click="open(item)"
        >
          <span class="icon-[lucide--film] text-2xl" />
          <span class="mt-1 line-clamp-2 text-[10px]">{{ item.name || '视频' }}</span>
        </div>
      </div>
      <div class="truncate px-1 py-1 text-xs" :title="item.name ?? ''">
        {{ item.name || '-' }}
      </div>
    </div>
  </div>
  <div v-else class="text-sm text-muted-foreground">暂无附件</div>
</template>
