<script setup lang="ts">
/**
 * 大屏组件渲染器：按组件类型渲染指标卡 / 图表 / 明细表 / 文本
 * @description 设计器画布与展示页共用，保证「所见即所得」。
 */
import type { EchartsUIType } from '@vben/plugins/echarts';

import type { ScreenRows } from './types';

import type { ReportScreenComponent } from '#/api';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { Spin } from 'ant-design-vue';

import { buildChartOption, statValueOf } from './chart-option';
import { formatNumber, isChartType, pickValue } from './types';

const props = defineProps<{
  component: ReportScreenComponent;
  /** 结果列名 → 显示名（明细表表头用） */
  labels?: Record<string, string>;
  /** 数据加载中 */
  loading?: boolean;
  rows: ScreenRows;
}>();

/** 是否走 ECharts 渲染（图表组件统一由 option 驱动） */
const isChart = computed(() => isChartType(props.component.type));

/** 自定义图表必须填写 option 才有内容可渲染 */
const hasChartContent = computed(
  () =>
    props.component.type !== 'custom' ||
    Boolean(props.component.optionJson?.trim()),
);

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

/** 明细表列：直接取结果集列名，表头优先用数据集字段显示名 */
const tableColumns = computed(() => {
  const first = props.rows[0];
  if (!first) {
    return [];
  }
  return Object.keys(first).map((key) => ({
    key,
    title: props.labels?.[key.toLowerCase()] ?? key,
  }));
});

const tableRows = computed(() =>
  props.rows.slice(0, 100).map((row, index) => ({ __key: index, ...row })),
);

const statValue = computed(() =>
  formatNumber(statValueOf(props.component, props.rows), 0),
);

/** 文本组件支持 {{now}} 占位：渲染为当前时间 */
const textContent = computed(() => {
  const text = props.component.text ?? '';
  return text.replaceAll(
    '{{now}}',
    new Date().toLocaleString('zh-CN', { hour12: false }),
  );
});

async function renderChart() {
  if (!isChart.value || !hasChartContent.value) {
    return;
  }
  await renderEcharts(buildChartOption(props.component, props.rows));
}

watch(
  () => [props.component, props.rows],
  () => renderChart(),
  { deep: true },
);

onMounted(() => renderChart());
</script>

<template>
  <div class="relative flex h-full w-full flex-col overflow-hidden">
    <div
      v-if="component.title && component.type !== 'text'"
      class="flex shrink-0 items-center justify-between gap-2 px-3 pt-2 text-sm font-medium text-[#cfe3ff]"
    >
      <span class="truncate">{{ component.title }}</span>
      <span
        v-if="component.type === 'table'"
        class="shrink-0 text-[11px] font-normal text-[#5f7695]"
      >
        共 {{ rows.length }} 行
      </span>
    </div>

    <div class="min-h-0 flex-1">
      <!-- 指标卡 -->
      <div
        v-if="component.type === 'stat'"
        class="flex h-full flex-col items-center justify-center gap-1"
      >
        <div class="flex items-baseline gap-1">
          <span
            class="text-[34px] leading-none font-semibold tabular-nums"
            :style="{ color: component.color || '#3ba7ff' }"
          >
            {{ statValue }}
          </span>
          <span v-if="component.unit" class="text-sm text-[#7d94b5]">
            {{ component.unit }}
          </span>
        </div>
        <div v-if="!component.title" class="text-xs text-[#7d94b5]">
          未配置标题
        </div>
      </div>

      <!-- 图表：统一由 ECharts option 渲染 -->
      <template v-else-if="isChart">
        <EchartsUI
          v-if="hasChartContent"
          ref="chartRef"
          height="100%"
          width="100%"
        />
        <div
          v-else
          class="flex h-full items-center justify-center px-4 text-center text-xs leading-relaxed text-[#5f7695]"
        >
          在右侧「属性 → 高级配置」填写 ECharts option 后生效
        </div>
      </template>

      <!-- 明细表 -->
      <div
        v-else-if="component.type === 'table'"
        class="h-full overflow-auto px-2 pb-2"
      >
        <table class="w-full border-collapse text-xs">
          <thead>
            <tr>
              <th
                v-for="column in tableColumns"
                :key="column.key"
                class="sticky top-0 z-10 border-b border-[#1e2f4a] bg-[#111d31] px-2 py-1.5 text-left font-medium whitespace-nowrap text-[#9fb7d6]"
              >
                {{ column.title }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in tableRows"
              :key="row.__key as number"
              class="transition-colors even:bg-[#0d1929] hover:bg-[#16274a]"
            >
              <td
                v-for="column in tableColumns"
                :key="column.key"
                class="border-b border-[#152439] px-2 py-1 whitespace-nowrap text-[#d4e4f7]"
              >
                {{ pickValue(row, column.key) ?? '-' }}
              </td>
            </tr>
            <tr v-if="tableRows.length === 0">
              <td
                class="px-2 py-6 text-center text-xs text-[#5f7695]"
                :colspan="Math.max(tableColumns.length, 1)"
              >
                暂无数据
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 文本 -->
      <div
        v-else-if="component.type === 'text'"
        class="flex h-full items-center px-3 text-sm whitespace-pre-wrap text-[#cfe3ff]"
        :style="{ color: component.color || '#cfe3ff' }"
      >
        {{ textContent }}
      </div>
    </div>

    <Spin
      v-if="loading"
      class="absolute inset-0 flex items-center justify-center bg-[#0b1220]/45"
      size="small"
    />
  </div>
</template>
