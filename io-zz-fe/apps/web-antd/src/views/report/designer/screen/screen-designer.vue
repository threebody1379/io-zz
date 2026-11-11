<script setup lang="ts">
import type { ScreenRows } from '../../screen/types';

/**
 * 大屏设计器（深色工作台：左侧组件库 + 中间画布 + 右侧属性面板）
 * @description
 * - 数据：每个组件各自绑定 report_dataset，一张画布可以引用多个数据集、放多个明细表；
 * - 布局：画布配置写进 report_def.view_config，展示页按同一份配置渲染；
 * - 预览：按数据集的 DSL 调设计器预览接口取数（与执行同一条翻译链）。
 */
import type {
  ReportDatasetDTO,
  ReportDataSourceDTO,
  ReportScreenComponent,
  ReportScreenComponentType,
  ReportScreenConfig,
} from '#/api';

import { computed, nextTick, reactive, ref, watch } from 'vue';

import { IconifyIcon } from '@vben/icons';

import { useResizeObserver } from '@vueuse/core';
import {
  Button,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Switch,
  TabPane,
  Tabs,
  Textarea,
} from 'ant-design-vue';

import { previewReportApi } from '#/api';

import ScreenViewer from '../../screen/screen-viewer.vue';
import ScreenWidget from '../../screen/screen-widget.vue';
import {
  createScreenComponent,
  datasetLabels,
  DEFAULT_SCREEN,
  isChartType,
  MIN_COMPONENT_H,
  MIN_COMPONENT_W,
  nextComponentId,
  parseDatasetDsl,
  SCREEN_PALETTE,
  SCREEN_PALETTE_GROUPS,
  screenFieldOptions,
  toScreenConfig,
} from '../../screen/types';
import CanvasItem from './canvas-item.vue';

const props = defineProps<{
  /** 可绑定的数据集：画布中的每个组件各自绑定其中一个 */
  datasets: ReportDatasetDTO[];
  /** 数据源列表：数据集 DSL 预览需要 dataSourceId */
  dataSources: ReportDataSourceDTO[];
  /** 已保存的画布配置（编辑时回填） */
  initialConfig?: ReportScreenConfig;
}>();

const config = reactive<ReportScreenConfig>({
  ...DEFAULT_SCREEN,
  components: [],
});
const rowsByDataset = ref<Record<string, ScreenRows>>({});
const loadingKeys = ref<Record<string, boolean>>({});
const selectedId = ref<string>();
const scale = ref(0.5);
const scaleMode = ref<'fit' | number>('fit');
const snapEnabled = ref(true);
const canvasViewport = ref<HTMLElement>();
const previewing = ref(false);
/** 全屏预览弹窗 */
const previewOpen = ref(false);
/** 文本组件的时间占位符（避免在模板里直接写插值符号） */
const nowPlaceholder = '{{now}}';

const selectedComponent = computed(() =>
  config.components.find((item) => item.id === selectedId.value),
);

/** 选中组件绑定的数据集 */
const selectedDataset = computed(() =>
  datasetOf(selectedComponent.value?.datasetId),
);

/** 当前组件的字段候选 */
const componentFieldOptions = computed(() =>
  screenFieldOptions(selectedDataset.value).map((item) => ({
    label: item.label,
    value: item.value,
  })),
);

/** 不同图表类型对字段的含义不同，属性面板按类型换文案 */
const fieldLabels = computed(() => {
  switch (selectedComponent.value?.type) {
    case 'funnel': {
      return { category: '阶段名称', value: '阶段数值' };
    }
    case 'gauge': {
      return { category: '指标名称（可选）', value: '指针数值' };
    }
    case 'heatmap': {
      return { category: 'X 轴维度', value: '热度数值' };
    }
    case 'radar': {
      return { category: '指标名称', value: '指标数值' };
    }
    case 'scatter': {
      return { category: 'X 轴字段', value: 'Y 轴字段' };
    }
    default: {
      return { category: '维度字段', value: '指标字段' };
    }
  }
});

/** 高级配置（ECharts option JSON）编辑态 */
const optionDraft = ref('');
const optionError = ref('');

watch(
  () => selectedComponent.value?.id,
  () => {
    optionDraft.value = selectedComponent.value?.optionJson ?? '';
    optionError.value = '';
  },
  { immediate: true },
);

/** 应用高级配置：校验 JSON 对象后写回组件，渲染时深合并到自动生成的 option 上 */
function applyOptionJson() {
  const component = selectedComponent.value;
  if (!component) {
    return;
  }
  const text = optionDraft.value.trim();
  if (!text) {
    component.optionJson = '';
    optionError.value = '';
    message.success('已清空高级配置');
    return;
  }
  try {
    const parsed = JSON.parse(text) as unknown;
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      throw new TypeError('需要是 JSON 对象，例如 {"legend":{"show":false}}');
    }
    component.optionJson = JSON.stringify(parsed, null, 2);
    optionDraft.value = component.optionJson;
    optionError.value = '';
    message.success('高级配置已应用');
  } catch (error) {
    optionError.value = `JSON 有误：${(error as Error).message}`;
  }
}

/** 数据集下拉 */
const datasetOptions = computed(() =>
  props.datasets.map((item) => ({
    label: `${item.name || item.code}（${item.code}）`,
    value: item.id as number,
  })),
);

/** 数据集被引用次数：一张大屏可以引用多个数据集，这里直观展示复用情况 */
const datasetUsage = computed(() => {
  const usage = new Map<number, number>();
  for (const item of config.components) {
    if (item.datasetId) {
      usage.set(item.datasetId, (usage.get(item.datasetId) ?? 0) + 1);
    }
  }
  return usage;
});

function datasetOf(datasetId?: number) {
  return props.datasets.find((item) => item.id === datasetId);
}

/** 画布区实际可用尺寸 → 自适应缩放 */
function fitScale() {
  const el = canvasViewport.value;
  if (!el) {
    return 0.5;
  }
  const width = el.clientWidth - 32;
  const height = el.clientHeight - 32;
  if (width <= 0 || height <= 0) {
    return 0.5;
  }
  return Math.max(
    0.1,
    Math.min(width / config.width, height / config.height, 1),
  );
}

/** 当前生效缩放 */
const activeScale = computed(() =>
  scaleMode.value === 'fit' ? scale.value : scaleMode.value,
);

function refreshScale() {
  if (scaleMode.value === 'fit') {
    scale.value = fitScale();
  }
}

useResizeObserver(canvasViewport, () => refreshScale());
nextTick(() => refreshScale());

const snapStep = computed(() => (snapEnabled.value ? (config.gap ?? 8) : 0));

/** 预览单个数据集（走设计器预览接口，与执行共用同一条 DSL 翻译链） */
async function previewDataset(dataset: ReportDatasetDTO) {
  const key = String(dataset.id);
  const dsl = parseDatasetDsl(dataset);
  const dataSourceId = props.dataSources.find(
    (item) => item.code === dataset.dataSource,
  )?.id;
  if (!dsl || !dataSourceId) {
    rowsByDataset.value[key] = [];
    return;
  }
  loadingKeys.value[key] = true;
  try {
    const result = await previewReportApi({
      dataSourceId,
      dsl,
      limitSize: Math.min(dsl.limit ?? 500, 500),
    });
    rowsByDataset.value[key] = result.rows ?? [];
  } catch {
    rowsByDataset.value[key] = [];
  } finally {
    loadingKeys.value[key] = false;
  }
}

/** 组件首次绑定数据集时按需取数（同一数据集只查一次） */
function ensureDatasetRows(datasetId?: number) {
  const dataset = datasetOf(datasetId);
  if (dataset && !rowsByDataset.value[String(dataset.id)]) {
    previewDataset(dataset);
  }
}

/** 只取本画布用到的数据集，避免无谓查询 */
function referencedDatasets() {
  const ids = new Set(
    config.components
      .map((item) => item.datasetId)
      .filter((id): id is number => typeof id === 'number'),
  );
  return props.datasets.filter((item) => item.id && ids.has(item.id));
}

/** 刷新画布用到的数据集数据 */
async function refreshAll(showMessage = false) {
  previewing.value = true;
  try {
    await Promise.all(referencedDatasets().map((item) => previewDataset(item)));
    if (showMessage) {
      message.success('数据已刷新');
    }
  } finally {
    previewing.value = false;
  }
}

/** 绑定数据集的默认维度/指标 */
function bindFields(
  component: ReportScreenComponent,
  dataset?: ReportDatasetDTO,
) {
  // 文本与自定义图表不取数，保持各自的独立配置
  if (component.type === 'text' || component.type === 'custom') {
    return;
  }
  const fields = screenFieldOptions(dataset);
  const dimension = fields.find((item) => item.role === 'DIMENSION');
  const measure = fields.find((item) => item.role === 'MEASURE');
  component.categoryField = dimension?.value ?? fields[0]?.value;
  component.valueField = measure?.value ?? dimension?.value;
  component.seriesField = undefined;
}

/**
 * 添加组件
 * @param datasetId 指定绑定的数据集；不传时沿用上一个组件的数据集，最后兜底第一个数据集
 */
function addComponent(
  type: ReportScreenComponentType,
  x?: number,
  y?: number,
  datasetId?: number,
) {
  if (
    type !== 'text' &&
    type !== 'custom' &&
    props.datasets.length === 0
  ) {
    message.warning(
      '请先在「报表中心-数据集」维护数据集，图表与明细表需要绑定数据',
    );
    return;
  }
  const fallbackId =
    type === 'text' || type === 'custom'
      ? undefined
      : (datasetId ??
        [...config.components].reverse().find((item) => item.datasetId)
          ?.datasetId ??
        props.datasets[0]?.id);
  const maxY = config.components.reduce(
    (bottom, item) => Math.max(bottom, item.y + item.h),
    0,
  );
  const component = createScreenComponent(
    type,
    x ?? 40,
    y ?? Math.min(maxY + 24, Math.max(0, config.height - 200)),
    fallbackId,
  );
  bindFields(component, datasetOf(fallbackId));
  config.components.push(component);
  selectedId.value = component.id;
  ensureDatasetRows(fallbackId);
}

/** 复制组件：多表格场景下按已有表格快速复制 */
function duplicateComponent(id: string) {
  const source = config.components.find((item) => item.id === id);
  if (!source) {
    return;
  }
  const copy: ReportScreenComponent = {
    ...source,
    id: nextComponentId(),
    x: Math.min(source.x + 24, Math.max(0, config.width - source.w)),
    y: Math.min(source.y + 24, Math.max(0, config.height - source.h)),
  };
  config.components.push(copy);
  selectedId.value = copy.id;
}

function removeComponent(id: string) {
  config.components = config.components.filter((item) => item.id !== id);
  if (selectedId.value === id) {
    selectedId.value = undefined;
  }
}

/** 图层顺序即渲染顺序，上移/下移调整遮挡关系 */
function moveLayer(id: string, offset: number) {
  const index = config.components.findIndex((item) => item.id === id);
  const target = index + offset;
  if (index < 0 || target < 0 || target >= config.components.length) {
    return;
  }
  const list = [...config.components];
  const [item] = list.splice(index, 1);
  list.splice(target, 0, item as ReportScreenComponent);
  config.components = list;
}

function patchComponent(patch: Partial<ReportScreenComponent>) {
  const component = selectedComponent.value;
  if (!component) {
    return;
  }
  Object.assign(component, patch);
}

/** 拖拽释放：按画布内坐标创建组件 */
function handleDrop(event: DragEvent) {
  event.preventDefault();
  const type = event.dataTransfer?.getData('text/plain') as
    | ReportScreenComponentType
    | undefined;
  if (!type || !SCREEN_PALETTE.some((item) => item.type === type)) {
    return;
  }
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect();
  addComponent(
    type,
    (event.clientX - rect.left) / (activeScale.value || 1),
    (event.clientY - rect.top) / (activeScale.value || 1),
  );
}

function handleDragStart(event: DragEvent, type: ReportScreenComponentType) {
  event.dataTransfer?.setData('text/plain', type);
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'copy';
  }
}

/** 切换组件绑定的数据集：重新补齐维度/指标并取数 */
function handleComponentDatasetChange(datasetId?: number) {
  const component = selectedComponent.value;
  if (!component) {
    return;
  }
  component.datasetId = datasetId;
  bindFields(component, datasetOf(datasetId));
  ensureDatasetRows(datasetId);
}

/** 数据集列表变化（新增/停用）后清理失效引用 */
function syncDatasetRefs() {
  const ids = new Set(props.datasets.map((item) => item.id));
  for (const component of config.components) {
    if (component.datasetId && !ids.has(component.datasetId)) {
      component.datasetId = undefined;
    }
  }
  refreshAll();
}

/** 回填已保存的画布配置 */
function applyInitial(cfg?: ReportScreenConfig) {
  if (!cfg) {
    return;
  }
  Object.assign(config, {
    ...DEFAULT_SCREEN,
    ...cfg,
    components: (cfg.components ?? []).map((item) => ({ ...item })),
  });
  selectedId.value = config.components[0]?.id;
  refreshAll();
}

watch(() => props.initialConfig, applyInitial, { immediate: true });

watch(() => props.datasets, () => syncDatasetRefs());

watch(
  () => [config.width, config.height],
  () => refreshScale(),
);

/** 暴露给大屏编辑页：组装保存用的展示配置（校验不通过返回 null） */
function buildConfig(): null | ReportScreenConfig {
  if (config.components.length === 0) {
    message.warning('请先添加至少一个组件');
    return null;
  }
  const ids = new Set(props.datasets.map((item) => item.id));
  for (const component of config.components) {
    // 文本 / 自定义图表不取数，不需要绑定数据集
    if (component.type === 'text' || component.type === 'custom') {
      continue;
    }
    if (!component.datasetId || !ids.has(component.datasetId)) {
      message.warning(
        `组件「${component.title || component.name}」未绑定有效数据集`,
      );
      return null;
    }
  }
  return toScreenConfig(config);
}

defineExpose({ buildConfig });
</script>

<template>
  <div class="flex min-h-0 w-full flex-1 gap-3 overflow-hidden bg-[#070d18] p-3">
    <!-- 左侧组件库 -->
    <aside
      class="flex w-[190px] shrink-0 flex-col gap-3 overflow-y-auto rounded-xl border border-[#16263d] bg-[#0a1424]/80 p-3"
    >
      <div class="flex items-center justify-between">
        <span class="text-xs font-semibold tracking-wide text-[#8ba6c9]">
          组件库
        </span>
        <span
          class="rounded bg-[#132541] px-1.5 py-0.5 text-[10px] text-[#6ea8e8]"
        >
          {{ SCREEN_PALETTE.length }} 个
        </span>
      </div>
      <div
        v-for="group in SCREEN_PALETTE_GROUPS"
        :key="group"
        class="flex flex-col gap-2"
      >
        <div class="flex items-center gap-1.5 text-[11px] text-[#5f7695]">
          <span class="h-px flex-1 bg-[#16263d]"></span>
          {{ group }}
          <span class="h-px flex-1 bg-[#16263d]"></span>
        </div>
        <div class="grid grid-cols-2 gap-2">
          <div
            v-for="item in SCREEN_PALETTE.filter((row) => row.group === group)"
            :key="item.type"
            class="group/palette flex cursor-grab flex-col items-center gap-1.5 rounded-lg border border-[#1e3350] bg-gradient-to-b from-[#101d31] to-[#0c1728] px-1 py-2.5 text-center transition hover:-translate-y-0.5 hover:border-[#2f6fb8] hover:shadow-[0_6px_16px_rgba(47,111,184,0.25)]"
            draggable="true"
            @click="addComponent(item.type)"
            @dragstart="handleDragStart($event, item.type)"
          >
            <span
              class="flex size-7 items-center justify-center rounded-md bg-[#132541] transition group-hover/palette:bg-[#1a3355]"
            >
              <IconifyIcon :icon="item.icon" class="size-4 text-[#6ea8e8]" />
            </span>
            <span class="text-[11px] text-[#a8c0dd]">{{ item.name }}</span>
          </div>
        </div>
      </div>
      <div
        class="mt-auto rounded-lg bg-[#0c1a2c] p-2 text-[11px] leading-relaxed text-[#4d6484]"
      >
        拖拽或点击添加组件；图表全部由 ECharts 渲染，可在属性面板写 option
        做深度定制。每个组件可单独绑定数据集，一张大屏可引用多个数据集、放多个明细表。
      </div>
    </aside>

    <!-- 中间画布 -->
    <div class="flex min-w-0 flex-1 flex-col gap-2">
      <div
        class="studio-bar flex flex-wrap items-center gap-2 rounded-xl border border-[#16263d] bg-[#0a1424]/80 px-3 py-2"
      >
        <span class="text-[11px] whitespace-nowrap text-[#5f7695]">
          大屏标题
        </span>
        <Input
          v-model:value="config.title"
          class="w-40"
          placeholder="大屏标题"
          size="small"
        />
        <span class="h-5 w-px bg-[#1b2c45]"></span>
        <Select
          :value="scaleMode"
          class="w-24"
          size="small"
          :options="[
            { label: '自适应', value: 'fit' },
            { label: '50%', value: 0.5 },
            { label: '75%', value: 0.75 },
            { label: '100%', value: 1 },
          ]"
          @change="(value) => (scaleMode = value as 'fit' | number)"
        />
        <span class="text-[11px] text-[#5f7695]">
          {{ config.width }}×{{ config.height }}
        </span>
        <label class="flex items-center gap-1 text-[11px] text-[#8ba6c9]">
          背景
          <input
            v-model="config.background"
            class="h-6 w-9 cursor-pointer rounded border border-[#1e3350] bg-transparent"
            type="color"
          />
        </label>
        <label class="flex items-center gap-1 text-[11px] text-[#8ba6c9]">
          吸附
          <Switch v-model:checked="snapEnabled" size="small" />
        </label>
        <div class="ml-auto flex items-center gap-2">
          <span class="text-[11px] text-[#4d6484]">
            {{ config.components.length }} 个组件
          </span>
          <Button size="small" :loading="previewing" @click="refreshAll(true)">
            刷新数据
          </Button>
          <Button size="small" type="primary" @click="previewOpen = true">
            预览
          </Button>
        </div>
      </div>

      <!-- 画布视口：点阵背景，便于对齐 -->
      <div
        ref="canvasViewport"
        class="relative min-h-0 flex-1 overflow-auto rounded-xl border border-[#16263d] bg-[#070d18] p-4"
        style="
          background-image: radial-gradient(#16263d 1px, transparent 1px);
          background-size: 20px 20px;
        "
        @click.self="selectedId = undefined"
      >
        <div
          class="relative mx-auto ring-1 ring-[#1b2c45]"
          :style="{
            width: `${config.width * activeScale}px`,
            height: `${config.height * activeScale}px`,
          }"
        >
          <div
            class="absolute top-0 left-0 origin-top-left overflow-hidden shadow-[0_18px_60px_rgba(0,0,0,0.55)]"
            :style="{
              width: `${config.width}px`,
              height: `${config.height}px`,
              transform: `scale(${activeScale})`,
              backgroundColor: config.background,
            }"
            @click.self="selectedId = undefined"
            @dragover.prevent
            @drop="handleDrop"
          >
            <!-- 标题栏 -->
            <div
              class="pointer-events-none absolute inset-x-0 top-0 flex h-16 flex-col items-center justify-center border-b border-[#1b3660]"
              style="
                background: linear-gradient(
                  180deg,
                  rgba(29, 78, 216, 0.28),
                  rgba(11, 18, 32, 0)
                );
              "
            >
              <span
                class="text-xl font-semibold tracking-[0.28em] text-[#dbeafe]"
              >
                {{ config.title || '数据大屏' }}
              </span>
              <span
                class="mt-1 h-px w-44 bg-gradient-to-r from-transparent via-[#3ba7ff] to-transparent"
              ></span>
            </div>

            <!-- 组件 -->
            <CanvasItem
              v-for="item in config.components"
              :key="item.id"
              :item="item"
              :scale="activeScale"
              :selected="item.id === selectedId"
              :snap="snapStep"
              @change="(patch) => Object.assign(item, patch)"
              @select="selectedId = item.id"
            >
              <div class="relative h-full w-full">
                <ScreenWidget
                  :component="item"
                  :labels="datasetLabels(datasetOf(item.datasetId))"
                  :loading="
                    item.datasetId ? loadingKeys[String(item.datasetId)] : false
                  "
                  :rows="
                    item.datasetId
                      ? (rowsByDataset[String(item.datasetId)] ?? [])
                      : []
                  "
                />
                <div
                  v-if="
                    item.type !== 'text' &&
                    item.type !== 'custom' &&
                    !item.datasetId
                  "
                  class="pointer-events-none absolute inset-0 flex items-center justify-center bg-[#0b1220]/75 text-[11px] text-[#8ba6c9]"
                >
                  未绑定数据集
                </div>
              </div>
            </CanvasItem>

            <div
              v-if="config.components.length === 0"
              class="absolute inset-0 flex flex-col items-center justify-center gap-2 text-sm text-[#3f5675]"
            >
              <IconifyIcon icon="lucide:layout-dashboard" class="size-8" />
              从左侧拖入组件开始设计大屏
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 右侧属性面板 -->
    <aside
      class="studio-panel flex w-[320px] shrink-0 flex-col rounded-xl border border-[#16263d] bg-[#0a1424]/90"
    >
      <Tabs class="screen-panel-tabs flex-1 overflow-hidden px-2" size="small">
        <!-- 属性 -->
        <TabPane key="props" tab="属性">
          <div class="h-full overflow-y-auto pb-4">
            <template v-if="selectedComponent">
              <div
                class="mb-3 flex items-center justify-between rounded-lg bg-[#0f1d31] px-2 py-1.5"
              >
                <span class="min-w-0 truncate text-xs text-[#cfe3ff]">
                  {{ selectedComponent.name }}
                  <span class="text-[10px] text-[#5f7695]">
                    ·
                    {{
                      ['custom', 'text'].includes(selectedComponent.type)
                        ? '无需数据集'
                        : datasetOf(selectedComponent.datasetId)?.name ||
                          '未绑定数据集'
                    }}
                  </span>
                </span>
                <span class="flex shrink-0 items-center">
                  <Button
                    size="small"
                    type="link"
                    @click="duplicateComponent(selectedComponent.id)"
                  >
                    复制
                  </Button>
                  <Button
                    danger
                    size="small"
                    type="link"
                    @click="removeComponent(selectedComponent.id)"
                  >
                    删除
                  </Button>
                </span>
              </div>
              <div class="grid grid-cols-2 gap-2">
                <div>
                  <div class="mb-1 text-[11px] text-[#5f7695]">X</div>
                  <InputNumber
                    :value="selectedComponent.x"
                    class="w-full"
                    :min="0"
                    size="small"
                    @change="(value) => patchComponent({ x: Number(value) || 0 })"
                  />
                </div>
                <div>
                  <div class="mb-1 text-[11px] text-[#5f7695]">Y</div>
                  <InputNumber
                    :value="selectedComponent.y"
                    class="w-full"
                    :min="0"
                    size="small"
                    @change="(value) => patchComponent({ y: Number(value) || 0 })"
                  />
                </div>
                <div>
                  <div class="mb-1 text-[11px] text-[#5f7695]">宽</div>
                  <InputNumber
                    :value="selectedComponent.w"
                    class="w-full"
                    :min="MIN_COMPONENT_W"
                    size="small"
                    @change="
                      (value) =>
                        patchComponent({
                          w: Math.max(MIN_COMPONENT_W, Number(value) || 0),
                        })
                    "
                  />
                </div>
                <div>
                  <div class="mb-1 text-[11px] text-[#5f7695]">高</div>
                  <InputNumber
                    :value="selectedComponent.h"
                    class="w-full"
                    :min="MIN_COMPONENT_H"
                    size="small"
                    @change="
                      (value) =>
                        patchComponent({
                          h: Math.max(MIN_COMPONENT_H, Number(value) || 0),
                        })
                    "
                  />
                </div>
              </div>

              <div class="mt-3">
                <div class="mb-1 text-[11px] text-[#5f7695]">标题</div>
                <Input
                  :value="selectedComponent.title"
                  size="small"
                  @change="
                    (event) =>
                      patchComponent({
                        title: (event.target as HTMLInputElement).value,
                      })
                  "
                />
              </div>

              <div class="mt-3 flex items-center gap-2">
                <div class="flex-1">
                  <div class="mb-1 text-[11px] text-[#5f7695]">主色</div>
                  <input
                    :value="selectedComponent.color"
                    class="h-7 w-full cursor-pointer rounded border border-[#1e3350] bg-transparent"
                    type="color"
                    @change="
                      (event) =>
                        patchComponent({
                          color: (event.target as HTMLInputElement).value,
                        })
                    "
                  />
                </div>
                <div class="flex-1">
                  <div class="mb-1 text-[11px] text-[#5f7695]">单位</div>
                  <Input
                    :value="selectedComponent.unit"
                    placeholder="如 元 / 单"
                    size="small"
                    @change="
                      (event) =>
                        patchComponent({
                          unit: (event.target as HTMLInputElement).value,
                        })
                    "
                  />
                </div>
              </div>

              <!-- 图表样式（ECharts 常用开关） -->
              <div
                v-if="isChartType(selectedComponent.type)"
                class="mt-3 flex flex-col gap-2 rounded-lg bg-[#0f1d31] px-2 py-2"
              >
                <div class="flex items-center justify-between">
                  <span class="text-[11px] text-[#5f7695]">显示数值标签</span>
                  <Switch
                    :checked="selectedComponent.showLabel === true"
                    size="small"
                    @change="
                      (checked) =>
                        patchComponent({ showLabel: Boolean(checked) })
                    "
                  />
                </div>
                <div
                  v-if="selectedComponent.type === 'line'"
                  class="flex items-center justify-between"
                >
                  <span class="text-[11px] text-[#5f7695]">平滑曲线</span>
                  <Switch
                    :checked="selectedComponent.smooth !== false"
                    size="small"
                    @change="
                      (checked) =>
                        patchComponent({ smooth: Boolean(checked) })
                    "
                  />
                </div>
                <div
                  v-if="
                    ['bar', 'line', 'pie', 'ring', 'scatter', 'funnel'].includes(
                      selectedComponent.type,
                    )
                  "
                  class="flex items-center justify-between"
                >
                  <span class="text-[11px] text-[#5f7695]">显示图例</span>
                  <Switch
                    :checked="selectedComponent.showLegend !== false"
                    size="small"
                    @change="
                      (checked) =>
                        patchComponent({ showLegend: Boolean(checked) })
                    "
                  />
                </div>
              </div>

              <!-- 高级配置：任意 ECharts option 片段，深合并到自动生成的配置 -->
              <div v-if="isChartType(selectedComponent.type)" class="mt-3">
                <div class="mb-1 flex items-center justify-between">
                  <span class="text-[11px] text-[#5f7695]">
                    高级配置（ECharts option）
                  </span>
                  <Button size="small" type="link" @click="applyOptionJson">
                    应用
                  </Button>
                </div>
                <Textarea
                  v-model:value="optionDraft"
                  class="font-mono text-[11px]"
                  :rows="6"
                  placeholder="{&quot;legend&quot;:{&quot;show&quot;:false},&quot;series&quot;:[{&quot;itemStyle&quot;:{&quot;borderRadius&quot;:8}}]}"
                />
                <div
                  v-if="optionError"
                  class="mt-1 text-[11px] text-[#ff7a9a]"
                >
                  {{ optionError }}
                </div>
                <div v-else class="mt-1 text-[10px] leading-relaxed text-[#4d6484]">
                  深合并到自动生成的图表配置，可用于主题、动画、多轴、markLine、dataZoom
                  等任意 ECharts 能力
                </div>
              </div>

              <div v-if="selectedComponent.type === 'text'" class="mt-3">
                <div class="mb-1 text-[11px] text-[#5f7695]">
                  文本内容（{{ nowPlaceholder }} 占位显示当前时间）
                </div>
                <Textarea
                  :value="selectedComponent.text"
                  :rows="4"
                  @change="
                    (event) =>
                      patchComponent({
                        text: (event.target as HTMLTextAreaElement).value,
                      })
                  "
                />
              </div>
            </template>
            <div v-else class="py-8 text-center text-xs text-[#4d6484]">
              在画布中选中组件后编辑属性
            </div>
          </div>
        </TabPane>

        <!-- 数据 -->
        <TabPane key="data" tab="数据">
          <div class="flex h-full flex-col gap-2 overflow-y-auto pb-4">
            <div class="text-[11px] leading-relaxed text-[#5f7695]">
              数据集在「报表中心 - 数据集」统一维护；每个组件各自绑定，
              一张大屏可以引用多个数据集。
            </div>
            <div
              v-for="dataset in datasets"
              :key="dataset.id"
              class="rounded-lg border px-2 py-2 transition"
              :class="
                selectedComponent?.datasetId === dataset.id
                  ? 'border-[#2f6fb8] bg-[#132541]'
                  : 'border-[#1e3350] bg-[#101c2f]'
              "
            >
              <div class="flex items-start justify-between gap-1">
                <div class="min-w-0">
                  <div class="truncate text-xs text-[#cfe3ff]">
                    {{ dataset.name || dataset.code }}
                  </div>
                  <div class="mt-0.5 truncate text-[10px] text-[#4d6484]">
                    {{ dataset.code }} ·
                    {{ screenFieldOptions(dataset).length }} 列 ·
                    {{ (rowsByDataset[String(dataset.id)] ?? []).length }} 行 ·
                    {{ datasetUsage.get(dataset.id as number) ?? 0 }} 个组件引用
                  </div>
                </div>
                <div class="flex shrink-0 items-center">
                  <Button
                    :disabled="
                      !selectedComponent ||
                      selectedComponent.type === 'text' ||
                      selectedComponent.type === 'custom'
                    "
                    size="small"
                    type="link"
                    @click="handleComponentDatasetChange(dataset.id)"
                  >
                    绑定
                  </Button>
                  <Button
                    size="small"
                    type="link"
                    @click="addComponent('table', undefined, undefined, dataset.id)"
                  >
                    加表格
                  </Button>
                </div>
              </div>
            </div>
            <div
              v-if="datasets.length === 0"
              class="py-6 text-center text-xs text-[#4d6484]"
            >
              还没有可用的数据集，请先到「报表中心 - 数据集」维护
            </div>

            <template
              v-if="
                selectedComponent &&
                selectedComponent.type !== 'text' &&
                selectedComponent.type !== 'custom'
              "
            >
              <div
                class="mt-2 border-t border-[#16263d] pt-2 text-xs font-medium text-[#8ba6c9]"
              >
                组件数据映射
              </div>
              <div>
                <div class="mb-1 text-[11px] text-[#5f7695]">绑定数据集</div>
                <Select
                  :options="datasetOptions"
                  :value="selectedComponent.datasetId"
                  class="w-full"
                  size="small"
                  @change="
                    (value) => handleComponentDatasetChange(value as number)
                  "
                />
              </div>
              <div>
                <div class="mb-1 text-[11px] text-[#5f7695]">
                  {{ fieldLabels.category }}
                </div>
                <Select
                  allow-clear
                  :options="componentFieldOptions"
                  :value="selectedComponent.categoryField"
                  class="w-full"
                  size="small"
                  @change="
                    (value) => patchComponent({ categoryField: value as string })
                  "
                />
                <div class="mt-2 mb-1 text-[11px] text-[#5f7695]">
                  {{ fieldLabels.value }}
                </div>
                <Select
                  allow-clear
                  :options="componentFieldOptions"
                  :value="selectedComponent.valueField"
                  class="w-full"
                  size="small"
                  @change="
                    (value) => patchComponent({ valueField: value as string })
                  "
                />
                <template
                  v-if="
                    ['bar', 'line', 'heatmap', 'scatter'].includes(
                      selectedComponent.type,
                    )
                  "
                >
                  <div class="mt-2 mb-1 text-[11px] text-[#5f7695]">
                    系列字段（可选）
                  </div>
                  <Select
                    allow-clear
                    :options="componentFieldOptions"
                    :value="selectedComponent.seriesField"
                    class="w-full"
                    size="small"
                    @change="
                      (value) => patchComponent({ seriesField: value as string })
                    "
                  />
                </template>
              </div>
            </template>
          </div>
        </TabPane>

        <!-- 图层 -->
        <TabPane key="layers" tab="图层">
          <div class="flex h-full flex-col gap-1 overflow-y-auto pb-4">
            <div
              v-for="(item, index) in config.components"
              :key="item.id"
              class="group/layer flex cursor-pointer items-center gap-1 rounded-lg border px-2 py-1.5 text-xs transition"
              :class="
                item.id === selectedId
                  ? 'border-[#2f6fb8] bg-[#132541] text-[#cfe3ff]'
                  : 'border-transparent bg-[#0c1728] text-[#8ba6c9] hover:bg-[#101c2f]'
              "
              @click="selectedId = item.id"
            >
              <span class="min-w-0 flex-1 truncate">
                {{ item.name }}{{ item.title ? `：${item.title}` : '' }}
                <span class="text-[10px] text-[#4d6484]">
                  · {{ datasetOf(item.datasetId)?.name || '无数据集' }}
                </span>
              </span>
              <span class="flex shrink-0 items-center">
                <Button
                  size="small"
                  type="link"
                  @click.stop="duplicateComponent(item.id)"
                >
                  复制
                </Button>
                <Button
                  size="small"
                  type="link"
                  @click.stop="moveLayer(item.id, -1)"
                >
                  上移
                </Button>
                <Button
                  size="small"
                  type="link"
                  :disabled="index === config.components.length - 1"
                  @click.stop="moveLayer(item.id, 1)"
                >
                  下移
                </Button>
              </span>
            </div>
            <div
              v-if="config.components.length === 0"
              class="py-6 text-center text-xs text-[#4d6484]"
            >
              暂无组件
            </div>
          </div>
        </TabPane>
      </Tabs>
    </aside>

    <!-- 全屏预览：与展示页同一套渲染 -->
    <Modal
      v-model:open="previewOpen"
      destroy-on-close
      :footer="null"
      title="大屏预览"
      width="92%"
    >
      <div class="h-[76vh] w-full">
        <ScreenViewer
          :config="config"
          :datasets="datasets"
          :loading-keys="loadingKeys"
          :rows-by-dataset="rowsByDataset"
        />
      </div>
    </Modal>
  </div>
</template>

<style scoped>
:deep(.screen-panel-tabs .ant-tabs-content-holder) {
  overflow: hidden;
}
:deep(.screen-panel-tabs .ant-tabs-tabpane) {
  height: 100%;
  overflow: hidden;
}

/* 深色面板：页签与边框配色 */
:deep(.screen-panel-tabs .ant-tabs-nav::before) {
  border-bottom-color: #16263d;
}
:deep(.screen-panel-tabs .ant-tabs-tab) {
  color: #7d94b5;
}
:deep(.screen-panel-tabs .ant-tabs-tab:hover) {
  color: #a8c0dd;
}
:deep(.screen-panel-tabs .ant-tabs-tab-active .ant-tabs-tab-btn) {
  color: #dbeafe;
  text-shadow: none;
}
:deep(.screen-panel-tabs .ant-tabs-ink-bar) {
  background: #3ba7ff;
}

/* 深色工作台的输入控件配色 */
.studio-bar :deep(.ant-input),
.studio-bar :deep(.ant-input-number),
.studio-bar :deep(.ant-select-selector),
.studio-panel :deep(.ant-input),
.studio-panel :deep(.ant-input-number),
.studio-panel :deep(.ant-select-selector),
.studio-panel :deep(.ant-input-textarea textarea) {
  border-color: #1e3350 !important;
  background-color: #0f1d31 !important;
  color: #cfe3ff !important;
}

.studio-bar :deep(.ant-input::placeholder),
.studio-panel :deep(.ant-input::placeholder),
.studio-bar :deep(.ant-select-selection-placeholder),
.studio-panel :deep(.ant-select-selection-placeholder),
.studio-bar :deep(.ant-select-arrow),
.studio-panel :deep(.ant-select-arrow),
.studio-panel :deep(.ant-input-number-input) {
  color: #7d94b5 !important;
}

.studio-bar :deep(.ant-select-selection-item),
.studio-panel :deep(.ant-select-selection-item) {
  color: #cfe3ff !important;
}

.studio-bar :deep(.ant-input:hover),
.studio-bar :deep(.ant-input:focus),
.studio-bar :deep(.ant-select:hover .ant-select-selector),
.studio-panel :deep(.ant-input:hover),
.studio-panel :deep(.ant-input:focus),
.studio-panel :deep(.ant-select:hover .ant-select-selector) {
  border-color: #2f6fb8 !important;
  box-shadow: none !important;
}
</style>
