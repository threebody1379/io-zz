<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { EchartsUIType } from '@vben/plugins/echarts';
import type {
  SnsAccountDTO,
  SnsAnalysisListQuery,
  SnsAnalysisMetricType,
  SnsAnalysisPageQuery,
  SnsAnalysisPlatform,
  SnsAnalysisSnapshotDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';
import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

import {
  Button,
  DatePicker,
  Drawer,
  Form,
  message,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  formatSnsAnalysisMetrics,
  getSnsAccountListApi,
  getSnsAnalysisPageApi,
  getSnsAnalysisPlatformOptions,
  pickSnsAnalysisMetric,
  SNS_ANALYSIS_METRIC_TYPE_OPTIONS,
  SNS_ANALYSIS_METRIC_KEY_LABELS,
  syncSnsAnalysisApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import SnsAnalysisDetail from './detail.vue';

/** 查询表单（日期范围单独维护，Dayjs 对象不混入请求体） */
const queryForm = reactive<{
  accountId?: number;
  platform?: SnsAnalysisPlatform;
  metricType?: SnsAnalysisMetricType;
}>({
  accountId: undefined,
  platform: undefined,
  metricType: undefined,
});
const statDateRange = ref<[any, any]>();

const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const syncing = ref(false);
const records = ref<SnsAnalysisSnapshotDTO[]>([]);
const total = ref(0);

const platformOptions = ref<WebOption[]>([]);
const accountOptions = ref<SnsAccountDTO[]>([]);
const accountMap = computed(() =>
  new Map(accountOptions.value.map((item) => [item.id, item])),
);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'platform', key: 'platform', title: '平台', width: 110 },
  { dataIndex: 'accountId', key: 'accountId', title: '所属账号', minWidth: 150 },
  { dataIndex: 'metricType', key: 'metricType', title: '指标类型', width: 120 },
  { dataIndex: 'statDate', key: 'statDate', title: '统计日期', width: 120 },
  { dataIndex: 'collectTime', key: 'collectTime', title: '采集时间', width: 175 },
  { dataIndex: 'metrics', key: 'metrics', title: '指标摘要', minWidth: 220 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 175 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function metricTypeText(code?: string) {
  return (
    SNS_ANALYSIS_METRIC_TYPE_OPTIONS.find((item) => item.code === code)?.name ??
    code ??
    '-'
  );
}

function accountText(id?: number) {
  if (id === undefined) return '-';
  const account = accountMap.value.get(id);
  return account
    ? account.nickname || account.platformAccountId || String(account.id)
    : String(id);
}

function metricsSummary(row: SnsAnalysisSnapshotDTO) {
  const items = formatSnsAnalysisMetrics(row.metrics).slice(0, 3);
  return items.length ? items.map((item) => `${item.label} ${item.value}`).join(' / ') : '-';
}

/** 复用查询条件：列表与趋势图共用同一组过滤条件 */
function buildQuery(): SnsAnalysisListQuery {
  const params: SnsAnalysisListQuery = {};
  if (queryForm.accountId) params.accountId = queryForm.accountId;
  if (queryForm.platform) params.platform = queryForm.platform;
  if (queryForm.metricType) params.metricType = queryForm.metricType;
  if (statDateRange.value?.[0]) {
    params.statDateFrom = statDateRange.value[0].format('YYYY-MM-DD');
  }
  if (statDateRange.value?.[1]) {
    params.statDateTo = statDateRange.value[1].format('YYYY-MM-DD');
  }
  return params;
}

async function loadData() {
  loading.value = true;
  try {
    const params: SnsAnalysisPageQuery = {
      ...buildQuery(),
      page: pager.current,
      pageSize: pager.pageSize,
      sort: ['statDate__DESC', 'collectTime__DESC'],
    };
    const pageData = await getSnsAnalysisPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
  loadTrend();
}

function handleReset() {
  queryForm.accountId = undefined;
  queryForm.platform = undefined;
  queryForm.metricType = undefined;
  statDateRange.value = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 手动同步：账号 + 指标类型必填，日期留空时后端默认同步昨天 */
async function handleSync() {
  if (!queryForm.accountId) {
    message.warning('请先选择要同步的账号');
    return;
  }
  if (!queryForm.metricType) {
    message.warning('请选择要同步的指标类型');
    return;
  }
  syncing.value = true;
  try {
    const params = {
      accountId: queryForm.accountId,
      metricType: queryForm.metricType,
      ...(statDateRange.value?.[0]
        ? { statDate: statDateRange.value[0].format('YYYY-MM-DD') }
        : {}),
      ...(statDateRange.value?.[1]
        ? { endDate: statDateRange.value[1].format('YYYY-MM-DD') }
        : {}),
    };
    const result = await syncSnsAnalysisApi(params);
    message.success(
      `同步完成：平台返回 ${result.collected ?? 0} 条，落库 ${result.inserted ?? 0} 条`,
    );
    loadData();
    loadTrend();
  } finally {
    syncing.value = false;
  }
}

function openDetail(row: SnsAnalysisSnapshotDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 趋势图：同日多次采集只保留最新一次，按日期升序展示各指标 */
const trendRows = ref<SnsAnalysisSnapshotDTO[]>([]);
const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

const trendPoints = computed(() => {
  const byDate = new Map<string, SnsAnalysisSnapshotDTO>();
  for (const row of trendRows.value) {
    const date = row.statDate?.slice(0, 10);
    if (!date) continue;
    const exist = byDate.get(date);
    if (!exist || (row.collectTime ?? '').localeCompare(exist.collectTime ?? '') > 0) {
      byDate.set(date, row);
    }
  }
  return [...byDate.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([date, row]) => ({ date, row }));
});

const trendKeys = computed(() => {
  const keys = new Set<string>();
  for (const { row } of trendPoints.value) {
    Object.keys(row.metrics ?? {}).forEach((key) => {
      if (key in SNS_ANALYSIS_METRIC_KEY_LABELS) keys.add(key);
    });
  }
  return [...keys];
});

const hasTrend = computed(() => trendPoints.value.length > 0 && trendKeys.value.length > 0);

function renderChart() {
  if (!hasTrend.value) return;
  renderEcharts({
    grid: {
      bottom: 40,
      containLabel: true,
      left: '1%',
      right: '2%',
      top: '8%',
    },
    legend: {
      bottom: 0,
      data: trendKeys.value.map((key) => SNS_ANALYSIS_METRIC_KEY_LABELS[key] ?? key),
    },
    series: trendKeys.value.map((key) => ({
      name: SNS_ANALYSIS_METRIC_KEY_LABELS[key] ?? key,
      type: 'line',
      smooth: true,
      data: trendPoints.value.map((point) =>
        pickSnsAnalysisMetric(point.row.metrics, key),
      ),
    })),
    tooltip: { trigger: 'axis' },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: trendPoints.value.map((point) => point.date),
    },
    yAxis: { type: 'value' },
  });
}

watch(trendPoints, renderChart, { deep: true });

async function loadTrend() {
  const params: SnsAnalysisPageQuery = {
    ...buildQuery(),
    page: 1,
    pageSize: 200,
    sort: ['statDate__ASC', 'collectTime__ASC'],
  };
  const pageData = await getSnsAnalysisPageApi(params);
  trendRows.value = pageData.records ?? [];
}

onMounted(() => {
  loadData();
  loadTrend();
  getSnsAnalysisPlatformOptions()
    .then((options) => {
      platformOptions.value = options;
    })
    .catch(() => {
      platformOptions.value = [];
    });
  getSnsAccountListApi({ limitSize: 200 })
    .then((list) => {
      accountOptions.value = list ?? [];
    })
    .catch(() => {
      accountOptions.value = [];
    });
});
</script>

<template>
  <Page content-class="!px-3 !py-4 sm:!px-4">
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          分析数据由平台同步产生，快照按统计日追加；单次同步最多 7 天，不传日期默认同步昨天
        </span>
      </template>
      <Form.Item label="所属账号" name="accountId">
        <Select
          v-model:value="queryForm.accountId"
          allow-clear
          class="w-full sm:w-48"
          placeholder="请选择账号"
          :options="accountOptions.map((item) => ({ label: item.nickname || item.platformAccountId, value: item.id }))"
        />
      </Form.Item>
      <Form.Item label="平台" name="platform">
        <Select
          v-model:value="queryForm.platform"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择平台"
          :options="platformOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="指标类型" name="metricType">
        <Select
          v-model:value="queryForm.metricType"
          allow-clear
          class="w-full sm:w-36"
          placeholder="请选择指标"
          :options="SNS_ANALYSIS_METRIC_TYPE_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="统计日期" name="statDateRange">
        <DatePicker.RangePicker
          v-model:value="statDateRange"
          class="w-full sm:w-64"
          format="YYYY-MM-DD"
        />
      </Form.Item>
    </QueryCard>

    <div class="mb-4 rounded-md border border-border bg-card p-4">
      <div class="mb-2 flex items-center justify-between">
        <span class="text-sm font-semibold">指标趋势</span>
        <span class="text-xs text-muted-foreground">同日多次采集取最新一次</span>
      </div>
      <div class="relative h-64">
        <EchartsUI ref="chartRef" class="h-full w-full" />
        <div
          v-if="!hasTrend"
          class="absolute inset-0 flex items-center justify-center text-sm text-muted-foreground"
        >
          暂无指标数据，选择账号与指标类型后点击「同步分析数据」
        </div>
      </div>
    </div>

    <TableCard>
      <template #actions>
        <Button :loading="syncing" type="primary" @click="handleSync">同步分析数据</Button>
      </template>

      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        row-key="id"
        :scroll="{ x: 'max-content' }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'platform'">
            {{ optionText(platformOptions, record.platform) }}
          </template>
          <template v-if="column.key === 'accountId'">
            {{ accountText(record.accountId) }}
          </template>
          <template v-if="column.key === 'metricType'">
            <Tag color="blue">{{ metricTypeText(record.metricType) }}</Tag>
          </template>
          <template v-if="column.key === 'metrics'">
            <span class="text-xs">{{ metricsSummary(record as SnsAnalysisSnapshotDTO) }}</span>
          </template>
          <template v-if="column.key === 'collectTime' || column.key === 'createTime'">
            {{ formatDateTime(record[column.key as 'collectTime' | 'createTime']) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as SnsAnalysisSnapshotDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="分析快照详情" width="min(560px, 100vw)">
      <SnsAnalysisDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
