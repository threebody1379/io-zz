<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsStockCheckActionParams,
  WmsStockCheckDTO,
  WmsStockCheckItemDiffDTO,
} from '#/api';

import { computed, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Input,
  InputNumber,
  message,
  Spin,
  Switch,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  confirmWmsStockCheckApi,
  countWmsStockCheckApi,
  getWmsStockCheckDetailApi,
  getWmsStockCheckDiffApi,
  recountWmsStockCheckApi,
} from '#/api';

type InlineAction = 'CONFIRM' | 'COUNT' | 'RECOUNT';

interface QtyRowView {
  itemId: number;
  lineNo?: number;
  skuName?: string;
  skuCode?: string;
  lpnCode?: string;
  locationCode?: string;
  bookQty?: number;
  version?: number;
  qty?: number;
  remark?: string;
}

const props = defineProps<{
  action: InlineAction;
  check: WmsStockCheckDTO;
}>();

const emit = defineEmits<{
  success: [];
}>();

const actionLabels: Record<InlineAction, string> = {
  COUNT: '录入实盘',
  RECOUNT: '复盘',
  CONFIRM: '差异确认',
};

const actionHints: Record<InlineAction, string> = {
  COUNT: '逐行录入实盘数量；未改动的行可点「同账面」快速确认。',
  RECOUNT: '再次复核数量，复盘值优先于实盘值作为最终实盘口径。',
  CONFIRM: '按「最终实盘 - 实时账面」生成 ADJUST 流水，会直接调整库存。',
};

const submitLabels: Record<InlineAction, string> = {
  COUNT: '提交实盘',
  RECOUNT: '提交复盘',
  CONFIRM: '确认差异',
};

const statusTexts: Record<string, string> = {
  CREATED: '已创建',
  COUNTING: '盘点中',
  RECOUNTING: '复盘中',
  CONFIRMED: '差异已确认',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
};

const loading = ref(false);
const saving = ref(false);
const detail = ref<null | WmsStockCheckDTO>(null);
const diffs = ref<WmsStockCheckItemDiffDTO[]>([]);
const rows = ref<QtyRowView[]>([]);
const onlyDiff = ref(false);
const reason = ref<string>();

const qtyColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', width: 180 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 140 },
  { dataIndex: 'locationCode', key: 'locationCode', title: '库位', width: 110 },
  { dataIndex: 'bookQty', key: 'bookQty', title: '账面', width: 90 },
  { dataIndex: 'qty', key: 'qty', title: '实盘数量', width: 120 },
  {
    dataIndex: 'previewDiff',
    key: 'previewDiff',
    title: '差异预览',
    width: 100,
  },
  { key: 'quick', title: '快捷', width: 80 },
  { dataIndex: 'remark', key: 'remark', title: '行备注', width: 152 },
];

const confirmColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', width: 320 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 190 },
  { dataIndex: 'bookQty', key: 'bookQty', title: '账面', width: 110 },
  {
    dataIndex: 'physicalQty',
    key: 'physicalQty',
    title: '最终实盘',
    width: 130,
  },
  { dataIndex: 'diffQty', key: 'diffQty', title: '差异', width: 110 },
  { dataIndex: 'lpnVersion', key: 'lpnVersion', title: 'LPN版本', width: 110 },
];

const current = computed<WmsStockCheckDTO>(() => detail.value ?? props.check);
const isQtyMode = computed(() => props.action !== 'CONFIRM');
const isConfirmMode = computed(() => props.action === 'CONFIRM');
const submitLabel = computed(() => submitLabels[props.action]);
const hasDifferences = computed(() =>
  diffs.value.some(
    (item) =>
      item.diffQty !== undefined &&
      item.diffQty !== null &&
      Number(item.diffQty) !== 0,
  ),
);
const needRecount = computed(
  () =>
    current.value.checkType === 'DYNAMIC' &&
    !current.value.recheckFlag &&
    hasDifferences.value,
);

const filledCount = computed(
  () => rows.value.filter((row) => row.qty !== undefined).length,
);

const qtySummary = computed(() => {
  const summary = { diffCount: 0, gainCount: 0, lossCount: 0, total: 0 };
  rows.value.forEach((row) => {
    const diff = previewDiff(row);
    if (diff === undefined || Number(diff) === 0) return;
    summary.diffCount += 1;
    summary.total += Number(diff);
    if (Number(diff) > 0) summary.gainCount += 1;
    else summary.lossCount += 1;
  });
  return summary;
});

const diffSummary = computed(() => {
  const summary = { count: 0, gainCount: 0, lossCount: 0, total: 0 };
  diffs.value.forEach((item) => {
    const diff = item.diffQty;
    if (diff === undefined || diff === null || Number(diff) === 0) return;
    summary.count += 1;
    summary.total += Number(diff);
    if (Number(diff) > 0) summary.gainCount += 1;
    else summary.lossCount += 1;
  });
  return summary;
});

const visibleRows = computed(() =>
  onlyDiff.value
    ? rows.value.filter((row) => {
        const diff = previewDiff(row);
        return diff !== undefined && Number(diff) !== 0;
      })
    : rows.value,
);

const visibleDiffs = computed(() =>
  onlyDiff.value
    ? diffs.value.filter(
        (item) =>
          item.diffQty !== undefined &&
          item.diffQty !== null &&
          Number(item.diffQty) !== 0,
      )
    : diffs.value,
);

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function diffText(value?: null | number) {
  if (value === undefined || value === null) return '-';
  return `${Number(value) > 0 ? '+' : ''}${Number(value).toFixed(3)}`;
}

function diffColor(value?: null | number) {
  if (value === undefined || value === null || Number(value) === 0) {
    return 'text-sm';
  }
  return Number(value) > 0 ? 'text-sm text-green-600' : 'text-sm text-red-600';
}

function previewDiff(row: QtyRowView) {
  if (row.bookQty === undefined || row.qty === undefined) return undefined;
  return Number(row.qty) - Number(row.bookQty);
}

function fillRowWithBook(row: QtyRowView) {
  if (row.bookQty === undefined) return;
  row.qty = Number(row.bookQty);
  row.remark = row.remark || '按账面确认';
}

function fillAllWithBook() {
  rows.value.forEach((row) => {
    if (row.bookQty !== undefined) row.qty = Number(row.bookQty);
  });
  message.success('已按账面数量填充全部明细');
}

function clearAllQty() {
  rows.value.forEach((row) => {
    row.qty = undefined;
  });
}

function buildRows() {
  const diffMap = new Map<number, WmsStockCheckItemDiffDTO>();
  diffs.value.forEach((item) => {
    if (item.itemId !== undefined) diffMap.set(item.itemId, item);
  });
  const items = current.value.items ?? [];
  rows.value = items.map((item) => {
    const diff = item.id === undefined ? undefined : diffMap.get(item.id);
    return {
      itemId: item.id as number,
      lineNo: item.lineNo,
      skuName: item.skuName,
      skuCode: item.skuCode,
      lpnCode: item.lpnCode,
      locationCode: item.locationCode,
      bookQty: diff?.bookQty,
      version: item.version,
      qty:
        props.action === 'RECOUNT'
          ? (diff?.recheckQty ??
            diff?.physicalQty ??
            item.recheckQty ??
            item.actualQty)
          : (item.actualQty ?? 0),
      remark: item.remark,
    };
  });
}

watch(
  () => [props.check.id, props.action] as const,
  async () => {
    detail.value = null;
    diffs.value = [];
    rows.value = [];
    reason.value = undefined;
    onlyDiff.value = isConfirmMode.value;
    loading.value = true;
    try {
      const [latest, diffRows] = await Promise.all([
        getWmsStockCheckDetailApi(props.check.id),
        getWmsStockCheckDiffApi(props.check.id).catch(() => []),
      ]);
      detail.value = latest;
      diffs.value = diffRows;
      if (isQtyMode.value) buildRows();
    } catch {
      detail.value = props.check;
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

async function submit(): Promise<boolean> {
  const check = current.value;
  if (check.id === undefined || check.version === undefined) {
    message.error('缺少盘点单版本号，请刷新后重试');
    return false;
  }

  const params: WmsStockCheckActionParams = {
    checkId: check.id,
    version: check.version,
  };

  if (isQtyMode.value) {
    if (!rows.value.length) {
      message.error('盘点明细为空，请先生成明细');
      return false;
    }
    const invalid = rows.value.find(
      (row) =>
        row.qty === undefined ||
        !Number.isFinite(Number(row.qty)) ||
        Number(row.qty) < 0,
    );
    if (invalid) {
      message.error(
        `第 ${invalid.lineNo ?? '-'} 行实盘数量无效，请输入不小于 0 的数字`,
      );
      return false;
    }
    params.items = rows.value.map((row) => ({
      itemId: row.itemId,
      version: row.version,
      qty: Number(row.qty),
      remark: row.remark?.trim() || undefined,
    }));
  } else {
    if (needRecount.value) {
      message.error('动态盘点存在差异，请先复盘再确认');
      return false;
    }
    if (hasDifferences.value && !reason.value?.trim()) {
      message.error('存在盘点差异，请填写差异原因');
      return false;
    }
    params.reason = reason.value?.trim() || undefined;
    params.items = diffs.value
      .filter(
        (item) => item.itemId !== undefined && item.lpnVersion !== undefined,
      )
      .map((item) => ({
        itemId: item.itemId as number,
        lpnVersion: item.lpnVersion,
      }));
  }

  saving.value = true;
  try {
    const api =
      props.action === 'COUNT'
        ? countWmsStockCheckApi
        : props.action === 'RECOUNT'
          ? recountWmsStockCheckApi
          : confirmWmsStockCheckApi;
    await api(params);
    message.success(`${actionLabels[props.action]}成功`);
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ needRecount, saving, submit, submitLabel });
</script>

<template>
  <Spin :spinning="loading" class="py-2">
    <div class="mb-3 flex items-start justify-between gap-4">
      <div>
        <div class="text-sm font-semibold">
          {{ actionLabels[action] }}
        </div>
        <div class="mt-1 text-xs text-text-tertiary">
          {{ actionHints[action] }}
        </div>
      </div>
      <Tag>
        {{ statusTexts[current.status ?? ''] || current.status || '-' }}
      </Tag>
    </div>

    <Alert
      v-if="isConfirmMode && needRecount"
      class="mb-3"
      message="动态盘点存在差异，请先复盘"
      description="当前差异由实时账面与实盘值产生，确认入口已禁用。请点击「复盘」录入复核数量后再确认。"
      show-icon
      type="warning"
    />

    <div class="mb-3 text-xs text-text-tertiary">
      盘点单 {{ current.code || '-' }} · 版本号 {{ current.version ?? '-' }}
    </div>

    <template v-if="isQtyMode">
      <div
        class="mb-2 flex flex-wrap items-center gap-x-4 gap-y-2 rounded border border-border px-3 py-2 text-xs"
      >
        <span>共 {{ rows.length }} 行，已填 {{ filledCount }} 行</span>
        <span>差异 {{ qtySummary.diffCount }} 行</span>
        <span>
          盘盈 {{ qtySummary.gainCount }} / 盘亏 {{ qtySummary.lossCount }}
        </span>
        <Button size="small" @click="fillAllWithBook">全部按账面</Button>
        <Button size="small" @click="clearAllQty">清空数量</Button>
        <label class="flex items-center gap-1">
          <Switch v-model:checked="onlyDiff" size="small" />
          仅看差异
        </label>
      </div>
      <Table
        :columns="qtyColumns"
        :data-source="visibleRows"
        :pagination="false"
        row-key="itemId"
        size="small"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-text-tertiary">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template v-else-if="column.key === 'bookQty'">
            {{ fmtQty(record.bookQty) }}
          </template>
          <template v-else-if="column.key === 'qty'">
            <InputNumber
              v-model:value="record.qty"
              :min="0"
              :precision="3"
              class="w-full"
              placeholder="请输入数量"
            />
          </template>
          <template v-else-if="column.key === 'previewDiff'">
            <span :class="diffColor(previewDiff(record as QtyRowView))">
              {{ diffText(previewDiff(record as QtyRowView)) }}
            </span>
          </template>
          <template v-else-if="column.key === 'quick'">
            <Button
              :disabled="record.bookQty === undefined"
              size="small"
              type="link"
              @click="fillRowWithBook(record as QtyRowView)"
            >
              同账面
            </Button>
          </template>
          <template v-else-if="column.key === 'remark'">
            <Input v-model:value="record.remark" placeholder="行备注" />
          </template>
        </template>
      </Table>
      <div
        v-if="!visibleRows.length"
        class="py-6 text-center text-sm text-text-tertiary"
      >
        {{ onlyDiff ? '当前没有差异行' : '暂无盘点明细' }}
      </div>
    </template>

    <template v-else>
      <div
        class="mb-2 flex flex-wrap items-center gap-x-4 gap-y-2 rounded border border-border px-3 py-2 text-xs"
      >
        <span>差异 {{ diffSummary.count }} 行</span>
        <span>
          盘盈 {{ diffSummary.gainCount }} / 盘亏 {{ diffSummary.lossCount }}
        </span>
        <span>
          合计差异
          <b :class="diffColor(diffSummary.total)">
            {{ diffText(diffSummary.total) }}
          </b>
        </span>
        <label class="flex items-center gap-1">
          <Switch v-model:checked="onlyDiff" size="small" />
          仅看差异行
        </label>
      </div>
      <Table
        :columns="confirmColumns"
        :data-source="visibleDiffs"
        :pagination="false"
        row-key="itemId"
        size="small"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-text-tertiary">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template
            v-else-if="
              ['bookQty', 'physicalQty'].includes(column.key as string)
            "
          >
            {{ fmtQty(record[column.key as string]) }}
          </template>
          <template v-else-if="column.key === 'diffQty'">
            <span :class="diffColor(record.diffQty)">
              {{ diffText(record.diffQty) }}
            </span>
          </template>
        </template>
      </Table>
      <div
        v-if="!visibleDiffs.length"
        class="py-6 text-center text-sm text-text-tertiary"
      >
        {{ onlyDiff ? '当前没有差异行' : '暂无盘点明细' }}
      </div>
      <div class="mt-3 flex items-center gap-3 text-sm">
        <span class="w-20 shrink-0 text-right text-xs text-text-tertiary">
          差异原因{{ hasDifferences ? ' *' : '' }}
        </span>
        <Input
          v-model:value="reason"
          class="max-w-96"
          placeholder="如：月度盘点盘亏 / 系统异常校正"
        />
      </div>
    </template>
  </Spin>
</template>
