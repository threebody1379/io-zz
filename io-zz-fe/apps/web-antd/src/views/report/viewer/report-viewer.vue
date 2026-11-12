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
  ReportColumnCondition,
  ReportColumnSummary,
  ReportDatasetDTO,
  ReportDefDTO,
  ReportListColumnConfig,
  ReportMode,
  ReportResult,
  ReportScreenConfig,
} from '#/api';

import { computed, h, ref, watch } from 'vue';

import {
  Empty,
  Spin,
  Table,
  TableSummaryCell,
  TableSummaryRow,
} from 'ant-design-vue';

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

/** 列表展示配置（report_def.view_config）：列配置 + 分组小计 + 分页 */
function parseListView(raw?: string) {
  const empty = {
    columns: [] as ReportListColumnConfig[],
    groupByField: undefined as string | undefined,
    pageSize: 20,
  };
  if (!raw) {
    return empty;
  }
  try {
    const parsed = JSON.parse(raw) as {
      columns?: ReportListColumnConfig[];
      groupByField?: string;
      pageSize?: number;
    };
    return {
      columns: Array.isArray(parsed.columns) ? parsed.columns : [],
      groupByField: parsed.groupByField,
      pageSize: parsed.pageSize ?? 20,
    };
  } catch {
    return empty;
  }
}

/** 解析后的列表展示配置（响应式） */
const listViewConfig = computed(() => parseListView(detail.value?.viewConfig));

/** 字段名(小写) → 列配置 */
const configMap = computed(
  () =>
    new Map(
      listViewConfig.value.columns.map((item) => [
        item.field.toLowerCase(),
        item,
      ]),
    ),
);

/** 分组小计字段（需在结果集中存在的维度列） */
const groupByField = computed(() => {
  const field = listViewConfig.value.groupByField;
  if (!field || !configMap.value.has(field.toLowerCase())) {
    return undefined;
  }
  return field;
});

/** 数值比较（排序用） */
function compareValues(a: unknown, b: unknown): number {
  if (a == null && b == null) return 0;
  if (a == null) return -1;
  if (b == null) return 1;
  const na = Number(a);
  const nb = Number(b);
  if (Number.isFinite(na) && Number.isFinite(nb)) return na - nb;
  return String(a).localeCompare(String(b));
}

/** 生成列筛选选项（按列去重值，最多 50 项） */
function buildFilters(field: string) {
  const values = (listResult.value?.rows ?? [])
    .map((r) => r[field])
    .filter((v) => v !== null && v !== undefined && v !== '');
  const uniq = [...new Set(values.map(String))].slice(0, 50);
  return uniq.map((v) => ({ text: v, value: v }));
}

/** 聚合计算（合计 / 分组小计用） */
function aggregate(values: unknown[], type: ReportColumnSummary): number {
  const nums = values.map((v) => {
    const n = Number(v);
    return Number.isFinite(n) ? n : 0;
  });
  switch (type) {
    case 'sum':
      return nums.reduce((a, b) => a + b, 0);
    case 'avg':
      return nums.length ? nums.reduce((a, b) => a + b, 0) / nums.length : 0;
    case 'count':
      return values.filter(
        (v) => v !== null && v !== undefined && v !== '',
      ).length;
    case 'max':
      return nums.length ? Math.max(...nums) : 0;
    case 'min':
      return nums.length ? Math.min(...nums) : 0;
    default:
      return 0;
  }
}

/** 数值 / 总计格式化 */
function formatNumber(value: unknown): string {
  if (value == null || value === '') return '';
  const n = Number(value);
  if (!Number.isFinite(n)) return String(value);
  return Number.isInteger(n) ? String(n) : n.toFixed(2);
}

/** 条件格式：命中第一条规则返回样式 */
function matchCondition(
  value: unknown,
  conditions?: ReportColumnCondition[],
): { background?: string; color?: string; text?: string } | undefined {
  if (!conditions?.length) return undefined;
  const str = value == null ? '' : String(value);
  const num = Number(value);
  for (const cond of conditions) {
    const cv = cond.value;
    const cvStr = cv == null ? '' : String(cv);
    let hit = false;
    switch (cond.op) {
      case 'EQ':
        hit = str === cvStr;
        break;
      case 'NE':
        hit = str !== cvStr;
        break;
      case 'GT':
        hit =
          Number.isFinite(num) &&
          Number.isFinite(Number(cv)) &&
          num > Number(cv);
        break;
      case 'GE':
        hit =
          Number.isFinite(num) &&
          Number.isFinite(Number(cv)) &&
          num >= Number(cv);
        break;
      case 'LT':
        hit =
          Number.isFinite(num) &&
          Number.isFinite(Number(cv)) &&
          num < Number(cv);
        break;
      case 'LE':
        hit =
          Number.isFinite(num) &&
          Number.isFinite(Number(cv)) &&
          num <= Number(cv);
        break;
      case 'IN': {
        const arr = Array.isArray(cv)
          ? cv.map(String)
          : cvStr.split(',').map((s) => s.trim()).filter(Boolean);
        hit = arr.includes(str);
        break;
      }
      case 'NOT_IN': {
        const arr = Array.isArray(cv)
          ? cv.map(String)
          : cvStr.split(',').map((s) => s.trim()).filter(Boolean);
        hit = !arr.includes(str);
        break;
      }
      case 'BETWEEN': {
        const arr = Array.isArray(cv)
          ? cv.map(String)
          : cvStr.split(',').map((s) => s.trim());
        if (arr.length >= 2 && Number.isFinite(num)) {
          hit = num >= Number(arr[0]) && num <= Number(arr[1]);
        }
        break;
      }
    }
    if (hit) {
      return {
        background: cond.background,
        color: cond.color,
        text: cond.text,
      };
    }
  }
  return undefined;
}

/** 结果列 → 表格列：展示配置驱动排序 / 筛选 / 冻结 / 条件格式 */
const columns = computed<TableColumnsType>(() => {
  const hasGroup = !!groupByField.value;
  return (listResult.value?.columns ?? []).map((column) => {
    const config = configMap.value.get(column.name.toLowerCase());
    const col: Record<string, unknown> = {
      dataIndex: column.name,
      ellipsis: true,
      key: column.name,
      title: config?.label || column.label || column.name,
      width: config?.width ?? 160,
    };
    if (config?.fixed) {
      col.fixed = config.fixed;
    }
    // 分组小计场景下禁用客户端排序，避免打乱分组
    if (!hasGroup && config?.sortable) {
      col.sorter = (a: Record<string, unknown>, b: Record<string, unknown>) =>
        compareValues(a[column.name], b[column.name]);
    }
    if (config?.filterable) {
      col.filters = buildFilters(column.name);
      col.onFilter = (value: unknown, record: Record<string, unknown>) =>
        String(record[column.name] ?? '') === String(value);
    }
    if (config?.conditions?.length) {
      col.customRender = ({
        text,
        record,
      }: {
        text: unknown;
        record: Record<string, unknown>;
      }) => {
        // 小计行：分组列显示「小计(组值)」，汇总列显示小计值，其余置空
        if (record.__isSubtotal) {
          if (
            groupByField.value &&
            column.name === groupByField.value &&
            record.__groupLabel !== undefined
          ) {
            return h('span', {}, `小计 (${record.__groupLabel})`);
          }
          if (config.summary && config.summary !== 'none') {
            return h(
              'span',
              { style: { fontWeight: '600' } },
              formatNumber(record[column.name]),
            );
          }
          return h('span', {}, '');
        }
        const m = matchCondition(text, config.conditions);
        if (m) {
          const style: Record<string, string> = {};
          if (m.color) style.color = m.color;
          if (m.background) style.background = m.background;
          return h('span', { style }, m.text ?? text);
        }
        return h('span', {}, text == null ? '' : String(text));
      };
    }
    return col as TableColumnsType[number];
  });
});

/** 原始结果行（带 __key） */
const baseRows = computed(() =>
  (listResult.value?.rows ?? []).map((row, index) => ({
    __key: index,
    ...row,
  })),
);

/** 展示行：分组小计时按分组字段插入小计虚拟行 */
const rows = computed(() => {
  const base = baseRows.value;
  const gf = groupByField.value;
  if (!gf) {
    return base;
  }
  const summaryCols = listViewConfig.value.columns.filter(
    (c) => c.summary && c.summary !== 'none',
  );
  const groups = new Map<string, Record<string, unknown>[]>();
  for (const row of base) {
    const key = String(row[gf] ?? '');
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key)!.push(row);
  }
  const out: Record<string, unknown>[] = [];
  let idx = base.length;
  for (const [key, items] of groups) {
    out.push(...items);
    const subtotal: Record<string, unknown> = {
      __groupLabel: key,
      __isSubtotal: true,
      __key: `subtotal-${idx++}`,
    };
    for (const col of summaryCols) {
      subtotal[col.field] = aggregate(
        items.map((r) => r[col.field]),
        col.summary!,
      );
    }
    out.push(subtotal);
  }
  return out;
});

/** 是否存在合计列（决定是否渲染总计行） */
const hasSummary = computed(() =>
  listViewConfig.value.columns.some(
    (c) => c.summary && c.summary !== 'none',
  ),
);

/** 总计行单元格（与 columns 等长，保证对齐） */
const summaryCells = computed(() => {
  const cfg = listViewConfig.value;
  const summaryCols = new Map(
    cfg.columns
      .filter((c) => c.summary && c.summary !== 'none')
      .map((c) => [c.field, c]),
  );
  const rowData = listResult.value?.rows ?? [];
  return cfg.columns.map((col, i) => {
    if (i === 0) return { text: '总计' };
    const sc = summaryCols.get(col.field);
    if (sc) {
      return {
        text: formatNumber(
          aggregate(
            rowData.map((r) => r[col.field]),
            sc.summary!,
          ),
        ),
      };
    }
    return { text: '' };
  });
});

/** 每页条数（列表展示配置） */
const pageSize = computed(() => listViewConfig.value.pageSize ?? 20);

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
          pageSize,
          showQuickJumper: true,
          showSizeChanger: true,
          showTotal: (total: number) => `共 ${total} 行`,
        }"
        :row-class-name="
          (record: Record<string, unknown>) =>
            record.__isSubtotal ? 'report-subtotal-row' : ''
        "
        :scroll="{ x: 'max-content' }"
      >
        <template v-if="hasSummary" #summary>
          <TableSummaryRow>
            <TableSummaryCell
              v-for="(cell, i) in summaryCells"
              :key="i"
              :index="i"
            >
              {{ cell.text }}
            </TableSummaryCell>
          </TableSummaryRow>
        </template>
      </Table>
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

<style scoped>
:deep(.report-subtotal-row > td) {
  background: rgb(250 250 250);
  font-weight: 600;
}
</style>
