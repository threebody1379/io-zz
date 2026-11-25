<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  WmsCoreLocationDTO,
  WmsCoreLpnDTO,
  WmsTransferDTO,
  WmsTransferReceiveLine,
  WmsTransferReceiveParams,
  WmsTransferShipLine,
  WmsTransferShipParams,
} from '#/api';

import { computed, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getWmsCoreLocationListApi,
  getWmsCoreLpnDetailApi,
  getWmsCoreLpnListApi,
  getWmsTransferDetailApi,
  receiveWmsTransferApi,
  shipWmsTransferApi,
} from '#/api';

type TransferAction = 'RECEIVE' | 'SHIP';

interface ShipLineRow {
  key: number;
  lpnId?: number;
  lpnVersion?: number;
  qty?: number;
  remark?: string;
}

interface ShipItemView {
  itemId: number;
  lineNo?: number;
  skuCode?: string;
  skuName?: string;
  remaining: number;
  lines: ShipLineRow[];
  lpnOptions: WmsCoreLpnDTO[];
}

interface ReceiveLineRow {
  key: number;
  lpnId?: number;
  targetLocationId?: number;
  remark?: string;
}

interface ReceiveItemView {
  itemId: number;
  lineNo?: number;
  skuCode?: string;
  skuName?: string;
  remaining: number;
  lines: ReceiveLineRow[];
  lpnOptions: WmsCoreLpnDTO[];
}

const props = defineProps<{
  action: TransferAction;
  order: WmsTransferDTO;
}>();

const emit = defineEmits<{
  success: [];
}>();

const actionLabels: Record<TransferAction, string> = {
  SHIP: '调拨发运',
  RECEIVE: '调入确认',
};

const statusTexts: Record<string, string> = {
  CREATED: '已创建',
  SHIPPED: '已发运',
  IN_TRANSIT: '在途中',
  RECEIVED: '已收货',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
};

const loading = ref(false);
const saving = ref(false);
const detail = ref<null | WmsTransferDTO>(null);
const shipRows = ref<ShipItemView[]>([]);
const receiveRows = ref<ReceiveItemView[]>([]);
const locationOptions = ref<{ label: string; value: number }[]>([]);
let rowKey = 0;

const shipColumns: TableColumnsType = [
  { dataIndex: 'lpnId', key: 'lpnId', title: '调出 LPN', minWidth: 260 },
  {
    dataIndex: 'availableQty',
    key: 'availableQty',
    title: '可用量',
    width: 100,
  },
  { dataIndex: 'qty', key: 'qty', title: '本次发运量', width: 140 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 150 },
  { key: 'operation', title: '操作', width: 70 },
];

const receiveColumns: TableColumnsType = [
  { dataIndex: 'lpnId', key: 'lpnId', title: '在途 LPN', minWidth: 260 },
  { dataIndex: 'totalQty', key: 'totalQty', title: '在途量', width: 100 },
  {
    dataIndex: 'targetLocationId',
    key: 'targetLocationId',
    title: '上架库位',
    width: 200,
  },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 150 },
  { key: 'operation', title: '操作', width: 70 },
];

const current = computed<WmsTransferDTO>(() => detail.value ?? props.order);
const submitLabel = computed(() =>
  props.action === 'SHIP' ? '确认发运' : '确认收货',
);

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function lpnLabel(lpn: WmsCoreLpnDTO) {
  const parts = [
    lpn.code || `LPN-${lpn.id}`,
    lpn.skuName || lpn.skuCode || '-',
    `可用 ${fmtQty(lpn.availableQty)}`,
  ];
  if (lpn.batchNo) parts.push(`批次 ${lpn.batchNo}`);
  return parts.join(' · ');
}

function inTransitLpnLabel(lpn: WmsCoreLpnDTO) {
  const parts = [
    lpn.code || `LPN-${lpn.id}`,
    lpn.skuName || lpn.skuCode || '-',
    `在途 ${fmtQty(lpn.totalQty)}`,
  ];
  if (lpn.batchNo) parts.push(`批次 ${lpn.batchNo}`);
  return parts.join(' · ');
}

function findLpn(options: WmsCoreLpnDTO[], lpnId?: number) {
  return options.find((lpn) => lpn.id === lpnId);
}

/** 同一 LPN 不重复选，且本次发运量不超过该 LPN 可用量与本行剩余计划量 */
function shipLineMaxQty(item: ShipItemView, row: ShipLineRow) {
  const lpn = findLpn(item.lpnOptions, row.lpnId);
  if (!lpn) return 0;
  const lpnUsed = item.lines
    .filter((line) => line !== row && line.lpnId === row.lpnId)
    .reduce((sum, line) => sum + Number(line.qty ?? 0), 0);
  const itemUsed = item.lines
    .filter((line) => line !== row)
    .reduce((sum, line) => sum + Number(line.qty ?? 0), 0);
  return Math.max(
    0,
    Math.min(
      Number(lpn.availableQty ?? 0) - lpnUsed,
      item.remaining - itemUsed,
    ),
  );
}

function shipLpnOptions(item: ShipItemView, row: ShipLineRow) {
  return item.lpnOptions
    .filter(
      (lpn) =>
        lpn.id === row.lpnId ||
        !item.lines.some((line) => line !== row && line.lpnId === lpn.id),
    )
    .map((lpn) => ({ label: lpnLabel(lpn), value: lpn.id }));
}

function receiveLpnOptions(item: ReceiveItemView, row: ReceiveLineRow) {
  return item.lpnOptions
    .filter(
      (lpn) =>
        lpn.id === row.lpnId ||
        !item.lines.some((line) => line !== row && line.lpnId === lpn.id),
    )
    .map((lpn) => ({ label: inTransitLpnLabel(lpn), value: lpn.id }));
}

function handleShipLpnChange(
  item: ShipItemView,
  row: ShipLineRow,
  value: SelectValue,
) {
  row.lpnId = typeof value === 'number' ? value : undefined;
  const lpn = findLpn(item.lpnOptions, row.lpnId);
  row.lpnVersion = lpn?.version;
  const usedByOthers = item.lines
    .filter((line) => line !== row)
    .reduce((sum, line) => sum + Number(line.qty ?? 0), 0);
  row.qty = lpn
    ? Math.max(
        0,
        Math.min(Number(lpn.availableQty ?? 0), item.remaining - usedByOthers),
      )
    : 0;
}

function handleReceiveLpnChange(row: ReceiveLineRow, value: SelectValue) {
  row.lpnId = typeof value === 'number' ? value : undefined;
}

function addShipLine(item: ShipItemView) {
  item.lines.push({ key: ++rowKey });
}

function removeShipLine(item: ShipItemView, row: ShipLineRow) {
  item.lines = item.lines.filter((line) => line.key !== row.key);
}

function addReceiveLine(item: ReceiveItemView) {
  item.lines.push({ key: ++rowKey });
}

function removeReceiveLine(item: ReceiveItemView, row: ReceiveLineRow) {
  item.lines = item.lines.filter((line) => line.key !== row.key);
}

async function loadShipRows(order: WmsTransferDTO) {
  const items = (order.items ?? []).filter(
    (item) =>
      item.id !== undefined &&
      Number(item.planQty ?? 0) - Number(item.shippedQty ?? 0) > 0,
  );
  const loaded = await Promise.all(
    items.map(async (item) => {
      const lpns = await getWmsCoreLpnListApi({
        warehouseId: order.fromWarehouseId,
        skuId: item.skuId,
        limitSize: 500,
      }).catch(() => []);
      const candidates = lpns.filter(
        (lpn) => Number(lpn.availableQty ?? 0) > 0,
      );
      const matched = item.batchNo
        ? candidates.filter((lpn) => lpn.batchNo === item.batchNo)
        : [];
      const others = item.batchNo
        ? candidates.filter((lpn) => lpn.batchNo !== item.batchNo)
        : candidates;
      const lpnOptions = [...matched, ...others];
      const first = lpnOptions[0];
      return {
        itemId: item.id as number,
        lineNo: item.lineNo,
        skuCode: item.skuCode,
        skuName: item.skuName,
        remaining: Number(item.planQty ?? 0) - Number(item.shippedQty ?? 0),
        lpnOptions,
        lines: first
          ? [
              {
                key: ++rowKey,
                lpnId: first.id,
                lpnVersion: first.version,
                qty: Math.min(
                  Number(first.availableQty ?? 0),
                  Number(item.planQty ?? 0) - Number(item.shippedQty ?? 0),
                ),
              },
            ]
          : [],
      } as ShipItemView;
    }),
  );
  shipRows.value = loaded;
}

async function loadReceiveRows(order: WmsTransferDTO) {
  const lpnIdsByItem = new Map<number, number[]>();
  (order.stockRecords ?? []).forEach((record) => {
    if (
      record.sourceType !== 'TRANSFER' ||
      record.bizType !== 'TRANSFER_IN' ||
      record.sourceItemId === undefined ||
      record.lpnId === undefined
    ) {
      return;
    }
    const ids = lpnIdsByItem.get(record.sourceItemId) ?? [];
    if (!ids.includes(record.lpnId)) ids.push(record.lpnId);
    lpnIdsByItem.set(record.sourceItemId, ids);
  });

  const uniqueIds = [...new Set([...lpnIdsByItem.values()].flat())];
  const lpns = await Promise.all(
    uniqueIds.map((id) => getWmsCoreLpnDetailApi(id).catch(() => null)),
  );
  const inTransit = new Map<number, WmsCoreLpnDTO>();
  lpns.forEach((lpn) => {
    if (
      lpn &&
      (lpn.locationId === undefined || lpn.locationId === null) &&
      Number(lpn.totalQty ?? 0) > 0
    ) {
      inTransit.set(lpn.id, lpn);
    }
  });

  receiveRows.value = (order.items ?? [])
    .filter(
      (item) =>
        item.id !== undefined &&
        Number(item.planQty ?? 0) - Number(item.receivedQty ?? 0) > 0,
    )
    .map((item) => {
      const itemId = item.id as number;
      const lpnOptions = (lpnIdsByItem.get(itemId) ?? [])
        .map((id) => inTransit.get(id))
        .filter((lpn): lpn is WmsCoreLpnDTO => !!lpn);
      return {
        itemId,
        lineNo: item.lineNo,
        skuCode: item.skuCode,
        skuName: item.skuName,
        remaining: Number(item.planQty ?? 0) - Number(item.receivedQty ?? 0),
        lpnOptions,
        lines: lpnOptions.map((lpn) => ({
          key: ++rowKey,
          lpnId: lpn.id,
        })),
      } as ReceiveItemView;
    });
}

watch(
  () => [props.order.id, props.action] as const,
  async () => {
    loading.value = true;
    detail.value = null;
    shipRows.value = [];
    receiveRows.value = [];
    locationOptions.value = [];
    rowKey = 0;
    try {
      const order = await getWmsTransferDetailApi(props.order.id);
      detail.value = order;
      if (props.action === 'SHIP') {
        await loadShipRows(order);
      } else {
        await loadReceiveRows(order);
        const locations = await getWmsCoreLocationListApi({
          warehouseId: order.toWarehouseId,
          status: 'ENABLE',
          limitSize: 500,
        }).catch(() => [] as WmsCoreLocationDTO[]);
        locationOptions.value = locations.map((item) => ({
          label:
            `${item.code || ''} ${item.name || ''}`.trim() || String(item.id),
          value: item.id,
        }));
      }
    } catch {
      message.error('调拨单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  const order = current.value;
  const orderId = order.id;
  const version = order.version ?? props.order.version;
  if (orderId === undefined || version === undefined) {
    message.error('缺少调拨单版本号，请刷新后重试');
    return false;
  }

  saving.value = true;
  try {
    if (props.action === 'SHIP') {
      const items: WmsTransferShipParams['items'] = [];
      const usedLpnIds = new Set<number>();
      for (const item of shipRows.value) {
        const lines: WmsTransferShipLine[] = [];
        for (const row of item.lines) {
          if (row.lpnId === undefined && row.qty === undefined) continue;
          const lpn = findLpn(item.lpnOptions, row.lpnId);
          if (!lpn || row.lpnVersion === undefined) {
            message.error(`第 ${item.lineNo ?? '-'} 行请选择调出 LPN`);
            return false;
          }
          if (usedLpnIds.has(lpn.id)) {
            message.error(`LPN ${lpn.code || lpn.id} 不能重复发运`);
            return false;
          }
          const qty = Number(row.qty ?? 0);
          if (!Number.isFinite(qty) || qty <= 0) {
            message.error(`第 ${item.lineNo ?? '-'} 行发运数量必须大于 0`);
            return false;
          }
          if (qty > shipLineMaxQty(item, row) + 1e-9) {
            message.error(
              `第 ${item.lineNo ?? '-'} 行发运数量不能超过 ${fmtQty(shipLineMaxQty(item, row))}`,
            );
            return false;
          }
          usedLpnIds.add(lpn.id);
          lines.push({
            lpnId: lpn.id,
            lpnVersion: row.lpnVersion,
            qty,
            remark: row.remark?.trim() || undefined,
          });
        }
        if (lines.length === 0) continue;
        const total = lines.reduce((sum, line) => sum + Number(line.qty), 0);
        if (total > item.remaining + 1e-9) {
          message.error(
            `第 ${item.lineNo ?? '-'} 行累计发运不能超过可发数量 ${fmtQty(item.remaining)}`,
          );
          return false;
        }
        items.push({ itemId: item.itemId, lines });
      }
      if (items.length === 0) {
        message.error('没有可发运的明细，请确认 LPN 可用量');
        return false;
      }
      await shipWmsTransferApi({ orderId, version, items });
    } else {
      const items: WmsTransferReceiveParams['items'] = [];
      const usedLpnIds = new Set<number>();
      for (const item of receiveRows.value) {
        const lines: WmsTransferReceiveLine[] = [];
        for (const row of item.lines) {
          const lpn = findLpn(item.lpnOptions, row.lpnId);
          if (!lpn) {
            message.error(`第 ${item.lineNo ?? '-'} 行请选择在途 LPN`);
            return false;
          }
          if (usedLpnIds.has(lpn.id)) {
            message.error(`LPN ${lpn.code || lpn.id} 不能重复收货`);
            return false;
          }
          if (row.targetLocationId === undefined) {
            message.error(`第 ${item.lineNo ?? '-'} 行请选择上架库位`);
            return false;
          }
          usedLpnIds.add(lpn.id);
          lines.push({
            lpnId: lpn.id,
            targetLocationId: row.targetLocationId,
            remark: row.remark?.trim() || undefined,
          });
        }
        if (lines.length > 0) items.push({ itemId: item.itemId, lines });
      }
      if (items.length === 0) {
        message.error('没有可收货的在途 LPN，请确认是否已发运');
        return false;
      }
      await receiveWmsTransferApi({ orderId, version, items });
    }
    message.success(`${actionLabels[props.action]}成功`);
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit, submitLabel });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      v-if="action === 'SHIP'"
      class="mb-3"
      message="按调出仓 LPN 逐行发运"
      description="扣减调出仓可用库存并在调入仓生成在途 LPN，两端流水同事务；可多次发运，累计不得超过计划量。"
      show-icon
      type="warning"
    />
    <Alert
      v-else
      class="mb-3"
      message="按在途 LPN 确认收货"
      description="在途 LPN 上架到调入仓库位并写 PUTAWAY 流水；数量取 LPN 实有量，无需手工录入。"
      show-icon
      type="info"
    />

    <div
      class="mb-3 flex flex-wrap items-center gap-x-4 gap-y-2 rounded border border-border px-3 py-2 text-xs"
    >
      <span>单据：{{ current.code || '-' }}</span>
      <span
        >状态：{{
          statusTexts[current.status ?? ''] || current.status || '-'
        }}</span
      >
      <span>调出仓：{{ current.fromWarehouseName || '-' }}</span>
      <span>调入仓：{{ current.toWarehouseName || '-' }}</span>
      <span>版本号：{{ current.version ?? '-' }}</span>
      <Tag>{{ actionLabels[action] }}</Tag>
    </div>

    <template v-if="action === 'SHIP'">
      <div
        v-for="item in shipRows"
        :key="item.itemId"
        class="mb-4 rounded border border-border p-3"
      >
        <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
          <div class="text-sm font-medium">
            行 {{ item.lineNo ?? '-' }} ·
            {{ item.skuName || item.skuCode || '-' }}
            <span class="ml-2 text-xs text-text-tertiary">
              可发 {{ fmtQty(item.remaining) }}
            </span>
          </div>
          <Button size="small" type="dashed" @click="addShipLine(item)">
            + 添加 LPN
          </Button>
        </div>
        <Table
          :columns="shipColumns"
          :data-source="item.lines"
          :pagination="false"
          row-key="key"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'lpnId'">
              <Select
                :options="shipLpnOptions(item, record as ShipLineRow)"
                :value="(record as ShipLineRow).lpnId"
                class="w-full"
                placeholder="请选择调出仓 LPN"
                show-search
                @change="
                  handleShipLpnChange(item, record as ShipLineRow, $event)
                "
              />
            </template>
            <template v-else-if="column.key === 'availableQty'">
              {{
                fmtQty(
                  findLpn(item.lpnOptions, (record as ShipLineRow).lpnId)
                    ?.availableQty,
                )
              }}
            </template>
            <template v-else-if="column.key === 'qty'">
              <InputNumber
                v-model:value="(record as ShipLineRow).qty"
                :max="shipLineMaxQty(item, record as ShipLineRow)"
                :min="0.001"
                :precision="3"
                class="w-full"
              />
            </template>
            <template v-else-if="column.key === 'remark'">
              <Input
                v-model:value="(record as ShipLineRow).remark"
                placeholder="行备注"
              />
            </template>
            <template v-else-if="column.key === 'operation'">
              <Button
                danger
                size="small"
                type="link"
                @click="removeShipLine(item, record as ShipLineRow)"
              >
                删除
              </Button>
            </template>
          </template>
        </Table>
        <div
          v-if="!item.lpnOptions.length"
          class="py-3 text-center text-xs text-text-tertiary"
        >
          调出仓无该 SKU 的可用 LPN
        </div>
      </div>
      <div
        v-if="!shipRows.length"
        class="py-6 text-center text-sm text-text-tertiary"
      >
        暂无可发运的计划明细
      </div>
    </template>

    <template v-else>
      <div
        v-for="item in receiveRows"
        :key="item.itemId"
        class="mb-4 rounded border border-border p-3"
      >
        <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
          <div class="text-sm font-medium">
            行 {{ item.lineNo ?? '-' }} ·
            {{ item.skuName || item.skuCode || '-' }}
            <span class="ml-2 text-xs text-text-tertiary">
              待收 {{ fmtQty(item.remaining) }}
            </span>
          </div>
          <Button size="small" type="dashed" @click="addReceiveLine(item)">
            + 添加收货行
          </Button>
        </div>
        <Table
          :columns="receiveColumns"
          :data-source="item.lines"
          :pagination="false"
          row-key="key"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'lpnId'">
              <Select
                :options="receiveLpnOptions(item, record as ReceiveLineRow)"
                :value="(record as ReceiveLineRow).lpnId"
                class="w-full"
                placeholder="请选择在途 LPN"
                show-search
                @change="
                  handleReceiveLpnChange(record as ReceiveLineRow, $event)
                "
              />
            </template>
            <template v-else-if="column.key === 'totalQty'">
              {{
                fmtQty(
                  findLpn(item.lpnOptions, (record as ReceiveLineRow).lpnId)
                    ?.totalQty,
                )
              }}
            </template>
            <template v-else-if="column.key === 'targetLocationId'">
              <Select
                v-model:value="(record as ReceiveLineRow).targetLocationId"
                :options="locationOptions"
                class="w-full"
                placeholder="请选择上架库位"
                show-search
              />
            </template>
            <template v-else-if="column.key === 'remark'">
              <Input
                v-model:value="(record as ReceiveLineRow).remark"
                placeholder="行备注"
              />
            </template>
            <template v-else-if="column.key === 'operation'">
              <Button
                danger
                size="small"
                type="link"
                @click="removeReceiveLine(item, record as ReceiveLineRow)"
              >
                删除
              </Button>
            </template>
          </template>
        </Table>
        <div
          v-if="!item.lpnOptions.length"
          class="py-3 text-center text-xs text-text-tertiary"
        >
          该明细暂无在途 LPN
        </div>
      </div>
      <div
        v-if="!receiveRows.length"
        class="py-6 text-center text-sm text-text-tertiary"
      >
        暂无可收货的计划明细
      </div>
    </template>
  </Spin>
</template>
