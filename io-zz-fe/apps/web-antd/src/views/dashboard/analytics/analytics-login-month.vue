<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { useSessionLoginMonth } from './use-session-login-month';

const { loadLoginMonth, loading, labels, values } = useSessionLoginMonth();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

/** 是否存在可渲染数据 */
const hasData = computed(() => values.value.length > 0);

/** 渲染月登录量（按月度的柱状图） */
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
      top: '2%',
    },
    series: [
      {
        barMaxWidth: 80,
        data: values.value,
        itemStyle: {
          color: '#5ab1ef',
        },
        type: 'bar',
      },
    ],
    tooltip: {
      axisPointer: {
        lineStyle: {
          width: 1,
        },
      },
      trigger: 'axis',
    },
    xAxis: {
      data: labels.value,
      type: 'category',
    },
    yAxis: {
      splitNumber: 4,
      type: 'value',
    },
  });
}

watch([labels, values], renderChart, { deep: true });

onMounted(() => {
  renderChart();
  loadLoginMonth();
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
