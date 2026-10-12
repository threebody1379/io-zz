<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { useSessionLoginTrend } from './use-session-login-trend';

const { loadLoginTrend, loading, dates, values } = useSessionLoginTrend();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

/** 是否存在可渲染数据 */
const hasData = computed(() => values.value.length > 0);

/** 渲染用户登录趋势（按日期的登录量折线图） */
function renderChart() {
  if (!hasData.value) {
    return;
  }
  renderEcharts({
    grid: {
      bottom: 0,
      containLabel: true,
      left: '1%',
      right: '1%',
      top: '3%',
    },
    series: [
      {
        areaStyle: {},
        data: values.value,
        itemStyle: {
          color: '#5ab1ef',
        },
        name: '登录量',
        smooth: true,
        type: 'line',
      },
    ],
    tooltip: {
      axisPointer: {
        lineStyle: {
          color: '#019680',
          width: 1,
        },
      },
      trigger: 'axis',
    },
    xAxis: {
      axisTick: {
        show: false,
      },
      boundaryGap: false,
      data: dates.value,
      splitLine: {
        lineStyle: {
          type: 'solid',
          width: 1,
        },
        show: true,
      },
      type: 'category',
    },
    yAxis: [
      {
        axisTick: {
          show: false,
        },
        splitArea: {
          show: true,
        },
        splitNumber: 4,
        type: 'value',
      },
    ],
  });
}

watch([dates, values], renderChart, { deep: true });

onMounted(() => {
  renderChart();
  loadLoginTrend();
});
</script>

<template>
  <div class="relative">
    <EchartsUI ref="chartRef" />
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
      暂无登录数据
    </div>
  </div>
</template>
