<script lang="ts" setup>
import type { AnalysisOverviewItem } from '@vben/common-ui';
import type { TabOption } from '@vben/types';

import { computed, onMounted } from 'vue';

import {
  AnalysisChartCard,
  AnalysisChartsTabs,
  AnalysisOverview,
} from '@vben/common-ui';
import {
  SvgBellIcon,
  SvgCakeIcon,
  SvgCardIcon,
  SvgDownloadIcon,
} from '@vben/icons';

import AnalyticsLoginTrend from './analytics-login-trend.vue';
import AnalyticsLoginStat from './analytics-login-stat.vue';
import AnalyticsOplogStat from './analytics-oplog-stat.vue';
import AnalyticsJobLogStat from './analytics-job-log-stat.vue';
import AnalyticsLoginMonth from './analytics-login-month.vue';
import { useAppStat } from './use-app-stat';
import { useJobLogStat } from './use-job-log-stat';
import { useSessionLoginMonth } from './use-session-login-month';
import { useSessionLoginTrend } from './use-session-login-trend';
import { useResourceStat } from './use-resource-stat';
import { useRoleStat } from './use-role-stat';
import { useUserStat } from './use-user-stat';

// 用户量取自 /iam/account/stat、应用量取自 /iam/app/stat、角色量取自 /iam/role/stat、
// 权限量取自 /iam/resource/stat（均全局聚合）
const { enabledCount, loadUserStat, totalCount } = useUserStat();
const { enabledCount: enabledAppCount, loadAppStat, totalCount: totalAppCount } =
  useAppStat();
const { enabledCount: enabledRoleCount, loadRoleStat, totalCount: totalRoleCount } =
  useRoleStat();
const {
  enabledCount: enabledResourceCount,
  loadResourceStat,
  totalCount: totalResourceCount,
} = useResourceStat();
const { loadJobLogStat } = useJobLogStat();
const { loadLoginMonth } = useSessionLoginMonth();
const { loadLoginTrend } = useSessionLoginTrend();

const overviewItems = computed<AnalysisOverviewItem[]>(() => [
  {
    icon: SvgCakeIcon,
    title: '应用量',
    totalTitle: '总应用量',
    totalValue: totalAppCount.value,
    value: enabledAppCount.value,
  },
  {
    icon: SvgCardIcon,
    title: '用户量',
    totalTitle: '总用户量',
    totalValue: totalCount.value,
    value: enabledCount.value,
  },
  {
    icon: SvgDownloadIcon,
    title: '角色量',
    totalTitle: '总角色量',
    totalValue: totalRoleCount.value,
    value: enabledRoleCount.value,
  },
  {
    icon: SvgBellIcon,
    title: '权限量',
    totalTitle: '总权限量',
    totalValue: totalResourceCount.value,
    value: enabledResourceCount.value,
  },
]);

const chartTabs: TabOption[] = [
  {
    label: '用户登录趋势',
    value: 'trends',
  },
  {
    label: '月登录量',
    value: 'visits',
  },
];

onMounted(() => {
  loadUserStat();
  loadAppStat();
  loadRoleStat();
  loadResourceStat();
  loadJobLogStat();
  loadLoginTrend();
  loadLoginMonth();
});
</script>

<template>
  <div class="p-5">
    <AnalysisOverview :items="overviewItems" />
    <AnalysisChartsTabs :tabs="chartTabs" class="mt-5">
      <template #trends>
        <AnalyticsLoginTrend />
      </template>
      <template #visits>
        <AnalyticsLoginMonth />
      </template>
    </AnalysisChartsTabs>

    <div class="mt-5 w-full md:flex">
      <AnalysisChartCard class="mt-5 md:mt-0 md:mr-4 md:w-1/3" title="访问数量">
        <AnalyticsLoginStat />
      </AnalysisChartCard>
      <AnalysisChartCard class="mt-5 md:mt-0 md:mr-4 md:w-1/3" title="访问来源">
        <AnalyticsOplogStat />
      </AnalysisChartCard>
      <AnalysisChartCard class="mt-5 md:mt-0 md:w-1/3" title="任务日志统计">
        <AnalyticsJobLogStat />
      </AnalysisChartCard>
    </div>
  </div>
</template>
