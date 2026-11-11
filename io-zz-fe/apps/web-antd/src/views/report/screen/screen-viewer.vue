<script setup lang="ts">
import type { ScreenRows } from './types';

/**
 * 大屏展示（只读渲染）
 * @description 按 report_def.view_config 的画布配置等比缩放铺满容器；
 * 各组件按 datasetId 取行数据（调用方用数据集执行接口查询后传入）。
 */
import type { ReportDatasetDTO, ReportScreenConfig } from '#/api';

import { computed, ref } from 'vue';

import { useResizeObserver } from '@vueuse/core';
import { Spin } from 'ant-design-vue';

import ScreenWidget from './screen-widget.vue';
import { datasetLabels } from './types';

const props = defineProps<{
  config: ReportScreenConfig;
  /** 画布引用到的数据集（用于取字段显示名） */
  datasets: ReportDatasetDTO[];
  loading?: boolean;
  /** 每个数据集数据加载中，key 为 datasetId */
  loadingKeys?: Record<string, boolean>;
  /** 数据集行数据，key 为 datasetId */
  rowsByDataset: Record<string, ScreenRows>;
}>();

const root = ref<HTMLElement>();
const size = ref({ height: 0, width: 0 });

useResizeObserver(root, (entries) => {
  const rect = entries[0]?.contentRect;
  if (rect) {
    size.value = { height: rect.height, width: rect.width };
  }
});

/** 等比缩放铺满容器并居中 */
const layout = computed(() => {
  const width = props.config.width || 1920;
  const height = props.config.height || 1080;
  const scale = Math.min(
    (size.value.width || width) / width,
    (size.value.height || height) / height,
  );
  return {
    left: Math.max(0, ((size.value.width || width) - width * scale) / 2),
    scale,
    top: Math.max(0, ((size.value.height || height) - height * scale) / 2),
  };
});

function datasetOf(datasetId?: number) {
  return props.datasets.find((item) => item.id === datasetId);
}

function rowsOf(datasetId?: number) {
  return datasetId ? (props.rowsByDataset[String(datasetId)] ?? []) : [];
}
</script>

<template>
  <div
    ref="root"
    data-screen-root
    class="relative h-full w-full overflow-hidden"
    :style="{ backgroundColor: config.background || '#0b1220' }"
  >
    <div
      data-screen-content
      class="absolute origin-top-left"
      :style="{
        width: `${config.width}px`,
        height: `${config.height}px`,
        transform: `scale(${layout.scale})`,
        left: `${layout.left}px`,
        top: `${layout.top}px`,
      }"
    >
      <!-- 顶部标题栏 -->
      <div
        class="absolute inset-x-0 top-0 flex h-16 flex-col items-center justify-center border-b border-[#1b3660]"
        style="
          background: linear-gradient(
            180deg,
            rgba(29, 78, 216, 0.28),
            rgba(11, 18, 32, 0)
          );
        "
      >
        <span class="text-xl font-semibold tracking-[0.28em] text-[#dbeafe]">
          {{ config.title || '数据大屏' }}
        </span>
        <span
          class="mt-1 h-px w-44 bg-gradient-to-r from-transparent via-[#3ba7ff] to-transparent"
        ></span>
      </div>

      <div
        v-for="item in config.components"
        :key="item.id"
        class="absolute overflow-hidden rounded-md border border-[#1b2c45] bg-[rgba(15,26,44,0.55)]"
        :style="{
          left: `${item.x}px`,
          top: `${item.y}px`,
          width: `${item.w}px`,
          height: `${item.h}px`,
          zIndex: 1,
        }"
      >
        <ScreenWidget
          :component="item"
          :labels="datasetLabels(datasetOf(item.datasetId))"
          :loading="item.datasetId ? loadingKeys?.[String(item.datasetId)] : false"
          :rows="rowsOf(item.datasetId)"
        />
      </div>

      <div
        v-if="config.components.length === 0"
        class="absolute inset-0 flex items-center justify-center text-sm text-[#3f5675]"
      >
        大屏还没有配置组件
      </div>
    </div>

    <Spin v-if="loading" class="absolute inset-0" />
  </div>
</template>
