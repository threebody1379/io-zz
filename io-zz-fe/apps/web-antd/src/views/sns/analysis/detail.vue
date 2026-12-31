<script setup lang="ts">
import type {
  SnsAnalysisSnapshotDTO,
  WebOption,
} from '#/api';

import { onMounted, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  formatSnsAnalysisMetrics,
  getSnsAccountListApi,
  getSnsAnalysisDetailApi,
  getSnsAnalysisPlatformOptions,
  SNS_ANALYSIS_METRIC_TYPE_OPTIONS,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SnsAnalysisSnapshotDTO>(null);
const loading = ref(false);

const platformOptions = ref<WebOption[]>([]);
const accountOptions = ref<{ id: number; label: string }[]>([]);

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
  return accountOptions.value.find((item) => item.id === id)?.label ?? String(id ?? '-');
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getSnsAnalysisDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('分析快照详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getSnsAnalysisPlatformOptions()
    .then((options) => {
      platformOptions.value = options;
    })
    .catch(() => {
      platformOptions.value = [];
    });
  getSnsAccountListApi({ limitSize: 200 })
    .then((list) => {
      accountOptions.value = (list ?? []).map((item) => ({
        id: item.id,
        label: item.nickname || item.platformAccountId || String(item.id),
      }));
    })
    .catch(() => {
      accountOptions.value = [];
    });
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">快照信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">平台</div>
          <div class="mt-1 break-all text-sm">
            {{ optionText(platformOptions, detailData.platform) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">所属账号</div>
          <div class="mt-1 break-all text-sm">{{ accountText(detailData.accountId) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">指标类型</div>
          <div class="mt-1 text-sm">{{ metricTypeText(detailData.metricType) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">统计日期</div>
          <div class="mt-1 text-sm">{{ detailData.statDate ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">采集时间</div>
          <div class="mt-1 text-sm">{{ formatDateTime(detailData.collectTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">创建时间</div>
          <div class="mt-1 text-sm">{{ formatDateTime(detailData.createTime) }}</div>
        </div>
      </div>

      <div class="mb-3 mt-6 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">指标明细</span>
        <Tag v-if="detailData.metricType" color="blue">
          {{ metricTypeText(detailData.metricType) }}
        </Tag>
      </div>
      <div v-if="formatSnsAnalysisMetrics(detailData.metrics).length" class="grid grid-cols-2 gap-3">
        <div
          v-for="item in formatSnsAnalysisMetrics(detailData.metrics)"
          :key="item.label"
          class="rounded-md border border-border px-3 py-2"
        >
          <div class="text-xs text-muted-foreground">{{ item.label }}</div>
          <div class="mt-1 text-base font-semibold">{{ item.value }}</div>
        </div>
      </div>
      <div v-else class="text-sm text-muted-foreground">暂无指标数据</div>

      <div class="mb-3 mt-6 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">原始报文</span>
      </div>
      <pre class="max-h-64 overflow-auto rounded-md bg-muted p-3 text-xs">{{
        JSON.stringify(detailData.metrics ?? {}, null, 2)
      }}</pre>
    </section>
    <div v-else-if="!loading" class="py-10 text-center text-sm text-muted-foreground">
      暂无数据
    </div>
  </Spin>
</template>
