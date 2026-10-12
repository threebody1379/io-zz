<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { computed, onMounted, ref, watch } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { useResourceStat } from './use-resource-stat';

const { loadResourceStat, loading, statusSlices, totalCount } =
  useResourceStat();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

/** 图表数据：过滤 0 值分组，避免出现无意义扇区 */
const chartData = computed(() =>
  statusSlices.value.filter((item) => item.value > 0),
);

/** 是否存在可渲染数据 */
const hasData = computed(() => chartData.value.length > 0);

/** 渲染权限状态环形图（圆心展示权限总量） */
function renderChart() {
  if (!hasData.value) {
    return;
  }
  renderEcharts({
    legend: {
      bottom: '2%',
      left: 'center',
    },
    series: [
      {
        animationDelay() {
          return Math.random() * 100;
        },
        animationEasing: 'exponentialInOut',
        animationType: 'scale',
        avoidLabelOverlap: false,
        color: ['#019680', '#5ab1ef', '#b6a2de', '#2ec7c9', '#ffb980'],
        data: chartData.value,
        emphasis: {
          label: {
            fontSize: '12',
            fontWeight: 'bold',
            show: true,
          },
        },
        itemStyle: {
          borderRadius: 10,
          borderWidth: 2,
        },
        label: {
          position: 'center',
          show: false,
        },
        labelLine: {
          show: false,
        },
        name: '权限量统计',
        radius: ['40%', '65%'],
        type: 'pie',
      },
    ],
    title: {
      left: 'center',
      subtext: '总权限量',
      text: String(totalCount.value),
      textAlign: 'center',
      top: '42%',
    },
    tooltip: {
      trigger: 'item',
    },
  });
}

watch([chartData, totalCount], renderChart, { deep: true });

onMounted(() => {
  renderChart();
  loadResourceStat();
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
      暂无权限数据
    </div>
  </div>
</template>
