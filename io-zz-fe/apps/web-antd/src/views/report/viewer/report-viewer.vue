<script setup lang="ts">
/**
 * 报表查看器（只读，可嵌入任意业务页面）
 * @description 按报表定义（report_def）渲染：
 * - LIST：执行主数据集，按 view_config.columns 配置渲染表格（未配置时按结果列展示）；
 * - SCREEN：解析画布配置，组件各自按 datasetId 并发取数后交给 ScreenViewer 等比缩放渲染。
 *
 * 用法：
 * - `<ReportViewer code="R..." />`（宽度自适应，列表模式推荐）
 * - `<ReportViewer :id="1" mode="SCREEN" class="h-[600px]" />`
 * 注意：大屏模式按容器尺寸等比缩放，调用方必须给容器确定高度（如 h-[600px]、Drawer 内容区、fixed 全屏）。
 * 免登录分享：传入自定义 loader（见 viewer/types.ts），组件其余逻辑不变。
 */
import type { TableColumnsType } from 'ant-design-vue';

import type { ReportLoader, ReportRef } from './types';

import type {
  ReportDatasetDTO,
  ReportDefDTO,
  ReportListColumnConfig,
  ReportMode,
  ReportResult,
  ReportScreenConfig,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Empty, Spin, Table } from 'ant-design-vue';

import ScreenViewer from '../screen/screen-viewer.vue';
import { parseScreenConfig } from '../screen/types';
import { defaultReportLoader } from './types';

/** 结果行（列名索引） */
type RowData = Record<string, unknown>;

const props = withDefaults(
  defineProps<{
    /** 报表编码（与 id 二选一） */
    code?: string;
    /** 大屏各数据集取数上限，默认 500 */
    datasetLimitSize?: number;
    /** 报表 ID（与 code 二选一，优先 id） */
    id?: number;
    /** 列表模式最大返回行数，默认 100 */
    limitSize?: number;
    /** 自定义取数实现（免登录分享页传入），缺省走登录态接口 */
    loader?: ReportLoader;
    /** 强制渲染模式，缺省按报表定义里的 mode */
    mode?: ReportMode;
    /** 列表报表的 DSL 命名参数（对应数据集 filter.param） */
    params?: Record<string, unknown>;
  }>(),
  {
    code: undefined,
    datasetLimitSize: 500,
    id: undefined,
    limitSize: 100,
    loader: undefined,
    mode: undefined,
    params: undefined,
  },
);

const emit = defineEmits<{
  /** 列表报表执行完成（行数 / 耗时等） */
  (e: 'executed', result: ReportResult): void;
  /** 报表定义加载完成 */
  (e: 'loaded', detail: ReportDefDTO): void;
}>();

const service = computed<ReportLoader>(() => props.loader ?? defaultReportLoader);

const loading = ref(false);
const error = ref('');
const detail = ref<ReportDefDTO>();
const listResult = ref<ReportResult>();

/** 大屏渲染态 */
const screenConfig = ref<ReportScreenConfig>();
const datasets = ref<ReportDatasetDTO[]>([]);
const rowsByDataset = ref<Record<string, RowData[]>>({});
const loadingKeys = ref<Record<string, boolean>>({});

const resolvedMode = computed<ReportMode>(
  () => props.mode ?? detail.value?.mode ?? 'LIST',
);

/** 列表展示配置（report_def.view_config.columns） */
function parseListColumns(raw?: string): ReportListColumnConfig[] {
  if (!raw) {
    return [];
  }
  try {
    const parsed = JSON.parse(raw) as { columns?: ReportListColumnConfig[] };
    return Array.isArray(parsed.columns) ? parsed.columns : [];
  } catch {
    return [];
  }
}

/** 结果列 → 表格列：优先用列表展示配置里的显示名与列宽 */
const columns = computed<TableColumnsType>(() => {
  const configs = parseListColumns(detail.value?.viewConfig);
  const configMap = new Map(
    configs.map((item) => [item.field.toLowerCase(), item]),
  );
  return (listResult.value?.columns ?? []).map((column) => {
    const config = configMap.get(column.name.toLowerCase());
    return {
      dataIndex: column.name,
      ellipsis: true,
      key: column.name,
      title: config?.label || column.label || column.name,
      width: config?.width ?? 160,
    };
  });
});

const rows = computed(() =>
  (listResult.value?.rows ?? []).map((row, index) => ({
    __key: index,
    ...row,
  })),
);

function refOf(): ReportRef {
  return { code: props.code, id: props.id };
}

/** 大屏：画布配置 + 各组件数据集并发取数 */
async function loadScreen(report: ReportDefDTO) {
  const config = parseScreenConfig(report.viewConfig);
  screenConfig.value = config;
  const datasetIds = [
    ...new Set(
      config.components
        .map((item) => item.datasetId)
        .filter((id): id is number => typeof id === 'number'),
    ),
  ];
  if (datasetIds.length === 0) {
    return;
  }
  // 数据集元数据用于表头/字段显示名，缺失只影响显示名
  if (service.value.listDatasets) {
    const all = await service.value
      .listDatasets()
      .catch(() => [] as ReportDatasetDTO[]);
    datasets.value = all.filter(
      (item) => item.id && datasetIds.includes(item.id),
    );
  }
  loadingKeys.value = Object.fromEntries(
    datasetIds.map((id) => [String(id), true]),
  );
  const entries = await Promise.all(
    datasetIds.map(async (datasetId) => {
      try {
        const result = await service.value.executeDataset(
          datasetId,
          props.datasetLimitSize,
        );
        return [String(datasetId), result.rows ?? []] as const;
      } catch {
        // 单个数据集失败只影响对应组件
        return [String(datasetId), [] as RowData[]] as const;
      } finally {
        loadingKeys.value[String(datasetId)] = false;
      }
    }),
  );
  rowsByDataset.value = Object.fromEntries(entries);
}

async function load() {
  if (props.id === undefined && !props.code) {
    error.value = '请传入报表 id 或 code';
    return;
  }
  loading.value = true;
  error.value = '';
  detail.value = undefined;
  listResult.value = undefined;
  screenConfig.value = undefined;
  datasets.value = [];
  rowsByDataset.value = {};
  loadingKeys.value = {};
  try {
    const report = await service.value.detail(refOf());
    detail.value = report;
    emit('loaded', report);
    if (resolvedMode.value === 'SCREEN') {
      await loadScreen(report);
    } else {
      const result = await service.value.executeReport(
        refOf(),
        props.params,
        props.limitSize,
      );
      listResult.value = result;
      emit('executed', result);
    }
  } catch (err) {
    error.value = err instanceof Error ? err.message : '报表加载失败';
  } finally {
    loading.value = false;
  }
}

watch(() => [props.code, props.id, props.mode], load, { immediate: true });

defineExpose({ detail, listResult, loading, reload: load });
</script>

<template>
  <div class="relative h-full w-full overflow-hidden">
    <!--
      内容区不能用 <Spin> 包裹：.ant-spin-nested-loading / .ant-spin-container 是 position:relative
      且高度 auto，会截断外层确定的高度（fixed 全屏、h-[600px]），大屏 ScreenViewer 按 h-full
      只能量到 0 高度而整块不可见；加载态改用下面绝对定位的遮罩层，不参与布局。
    -->
    <template v-if="error">
      <div class="flex h-full items-center justify-center py-10">
        <Empty :description="error" />
      </div>
    </template>

    <template v-else-if="resolvedMode === 'SCREEN'">
      <!-- ScreenViewer 必须是「有确定高度」容器的直接子节点，等比缩放才量得到尺寸 -->
      <ScreenViewer
        v-if="screenConfig"
        :config="screenConfig"
        :datasets="datasets"
        :loading-keys="loadingKeys"
        :rows-by-dataset="rowsByDataset"
      />
      <div v-else class="flex h-full items-center justify-center py-10">
        <Empty v-if="!loading" description="暂无画布配置" />
      </div>
    </template>

    <template v-else-if="columns.length > 0">
      <Table
        row-key="__key"
        size="small"
        :columns="columns"
        :data-source="rows"
        :pagination="{
          pageSize: 20,
          showSizeChanger: true,
          showTotal: (total: number) => `共 ${total} 行`,
        }"
        :scroll="{ x: 'max-content' }"
      />
    </template>

    <div v-else class="flex h-full items-center justify-center py-10">
      <Empty
        v-if="!loading"
        description="暂无数据（请确认数据集 DSL 已配置且数据源可用）"
      />
    </div>

    <!-- 加载遮罩：浮在内容之上，不占用/不打断高度链 -->
    <div
      v-if="loading"
      class="pointer-events-none absolute inset-0 z-10 flex items-center justify-center"
    >
      <Spin />
    </div>
  </div>
</template>
