<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { onMounted, ref } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import { getAccountSessionLoginTypeOptions, getAccountSessionStatApi } from '#/api';

const props = defineProps<{ accountId?: number }>();

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

/** 登录方式编码 → 名称（用于图例/标签展示） */
const loginTypeMap = ref<Record<string, string>>({});

/** 加载登录方式字典（失败回退编码直显） */
async function loadLoginTypeOptions() {
  const options = await getAccountSessionLoginTypeOptions();
  loginTypeMap.value = Object.fromEntries(
    options.map((item) => [item.code, item.name]),
  );
}

/** 按登录方式分组统计登录次数（不传 accountId 为全局统计，传入则仅统计该账号） */
async function loadStat() {
  const rows = await getAccountSessionStatApi({
    ...(props.accountId ? { accountId: props.accountId } : {}),
    stat: {
      groupByFields: [{ field: 'loginType' }],
      items: [{ statType: 'COUNT', field: 'loginType' }],
    },
  });

  const data = rows.map((row) => {
    const loginType = row.loginType ?? '';
    // 聚合列未指定 alias，取除分组字段（loginType）外的数值作为统计结果
    const count = Number(
      Object.entries(row).find(([key]) => key !== 'loginType')?.[1] ?? 0,
    );
    return {
      name: loginTypeMap.value[loginType] ?? loginType ?? '未知',
      value: count,
    };
  });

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
        color: ['#5ab1ef', '#b6a2de', '#67e0e3', '#2ec7c9', '#ffb980'],
        data,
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
        name: '用户登录统计',
        radius: ['40%', '65%'],
        type: 'pie',
      },
    ],
    tooltip: {
      trigger: 'item',
    },
  });
}

onMounted(async () => {
  await Promise.all([loadLoginTypeOptions(), loadStat()]);
});
</script>

<template>
  <EchartsUI ref="chartRef" />
</template>
