<script setup lang="ts">
/**
 * 报表对外分享公开页（免登录）：通过短链 / 长链访问，按分享令牌拉取报表并渲染。
 * 支持：免登录访问、按分享配置的刷新频率自动重新取数、有效期过期后后端拒绝访问。
 */
import type { ReportDatasetDTO, ReportDefDTO } from '#/api';

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';

import { Empty, Spin } from 'ant-design-vue';

import ReportViewer from '../viewer/report-viewer.vue';
import type { ReportLoader, ReportRef } from '../viewer/types';
import {
  executeReportShareApi,
  getReportSharePublicViewApi,
  type ReportSharePublicView,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const route = useRoute();
const token = computed(() => String(route.params.token ?? ''));

const loading = ref(true);
const error = ref('');
const view = ref<ReportSharePublicView>();
const lastRefresh = ref('');
const viewerRef = ref<InstanceType<typeof ReportViewer>>();

/** 免登录取数实现：所有请求携带分享令牌，复用 ReportViewer 渲染逻辑 */
const loader: ReportLoader = {
  async detail(_ref: ReportRef): Promise<ReportDefDTO> {
    if (!view.value) {
      throw new Error('分享已失效');
    }
    return view.value.def;
  },
  async executeDataset(datasetId: number, limitSize?: number) {
    return executeReportShareApi({ code: token.value, datasetId, limitSize });
  },
  async executeReport(
    _ref: ReportRef,
    params?: Record<string, unknown>,
    limitSize?: number,
  ) {
    return executeReportShareApi({ code: token.value, params, limitSize });
  },
  async listDatasets(): Promise<ReportDatasetDTO[]> {
    return view.value?.datasets ?? [];
  },
};

let timer: ReturnType<typeof setInterval> | undefined;

function stopTimer() {
  if (timer) {
    clearInterval(timer);
    timer = undefined;
  }
}

function startTimer() {
  stopTimer();
  const interval = view.value?.refreshInterval;
  if (!interval || interval <= 0) {
    return;
  }
  timer = setInterval(() => {
    lastRefresh.value = formatDateTime(new Date().toISOString());
    viewerRef.value?.reload();
  }, interval * 1000);
}

async function load() {
  loading.value = true;
  error.value = '';
  view.value = undefined;
  stopTimer();
  try {
    const data = await getReportSharePublicViewApi(token.value);
    view.value = data;
    lastRefresh.value = formatDateTime(new Date().toISOString());
    startTimer();
  } catch (err) {
    error.value = err instanceof Error ? err.message : '分享不存在或已失效';
  } finally {
    loading.value = false;
  }
}

watch(token, load, { immediate: true });
onMounted(() => {
  if (!token.value) {
    error.value = '缺少分享令牌';
    loading.value = false;
  }
});
onBeforeUnmount(stopTimer);
</script>

<template>
  <div class="flex h-screen w-screen flex-col bg-[#0b1220] text-white">
    <!-- 顶部信息条 -->
    <div
      class="flex shrink-0 items-center justify-between border-b border-white/10 px-4 py-2 text-xs"
    >
      <div class="flex items-center gap-3">
        <span class="font-semibold">
          {{ view?.def?.name || '报表分享' }}
        </span>
        <span v-if="view?.refreshInterval" class="text-white/60">
          每 {{ view.refreshInterval }} 秒自动刷新
        </span>
        <span v-if="lastRefresh" class="text-white/40">
          最近刷新：{{ lastRefresh }}
        </span>
      </div>
      <div class="text-white/40">
        <span v-if="view?.expireAt">有效期至 {{ view.expireAt }}</span>
        <span v-else>长期有效</span>
      </div>
    </div>

    <!-- 内容区 -->
    <div class="relative flex-1 overflow-hidden">
      <Spin v-if="loading" class="absolute inset-0" />
      <Empty
        v-else-if="error"
        :description="error"
        class="absolute inset-0"
      />
      <ReportViewer
        v-else-if="view"
        ref="viewerRef"
        :code="token"
        :loader="loader"
        :mode="view.mode"
      />
    </div>
  </div>
</template>
