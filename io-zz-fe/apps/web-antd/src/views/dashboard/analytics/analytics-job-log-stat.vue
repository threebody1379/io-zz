<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { useJobLogStat } from './use-job-log-stat';

const { loadJobLogStat, loading, slices, totalCount } = useJobLogStat();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

/** 图表数据（按数量降序） */
const chartData = computed(() => slices.value);

/** 是否存在可渲染数据 */
const hasData = computed(() => chartData.value.length > 0);

/** 渲染任务日志来源（按服务名分组）横向柱状图 */
function renderChart() {
  if (!hasData.value) {
    return;
  }
  const names = chartData.value.map((item) => item.name);
  const values = chartData.value.map((item) => item.value);
  renderEcharts({
    grid: {
      bottom: 8,
      containLabel: true,
      left: 8,
      right: 24,
      top: 16,
    },
    tooltip: {
      axisPointer: {
        type: 'shadow',
      },
      trigger: 'axis',
    },
    xAxis: {
      type: 'value',
    },
    yAxis: {
      axisLine: {
        show: false,
      },
      axisTick: {
        show: false,
      },
      data: names,
      inverse: true,
      type: 'category',
    },
    series: [
      {
        animationDelay() {
          return Math.random() * 100;
        },
        animationEasing: 'exponentialInOut',
        animationType: 'scale',
        barWidth: '55%',
        data: values,
        itemStyle: {
          borderRadius: [0, 4, 4, 0],
          color: '#b6a2de',
        },
        label: {
          position: 'right',
          show: true,
        },
        type: 'bar',
      },
    ],
  });
}

watch([chartData, totalCount], renderChart, { deep: true });

onMounted(() => {
  renderChart();
  loadJobLogStat();
});
</script>

<template>
  <div class="relative h-[300px]">
    <EchartsUI ref="chartRef" height="100%" />
    <div
      v-if="loading && !hasData"
      class="absolute inset-0 flex items-center justify-center bg-background text-sm text-muted-foreground"
    >
      加载中...
    </div>
    <div
      v-else-if="!hasData"
      class="absolute inset-0 flex items-center justify-center bg-background text-sm text-muted-foreground"
    >
      暂无任务日志数据
    </div>
  </div>
</template>
