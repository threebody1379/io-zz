<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreStockBizType,
  WmsCoreStockDirection,
  WmsOutboundCheckStatus,
  WmsOutboundOrderDTO,
  WmsOutboundPickStatus,
  WmsOutboundStatus,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Table, Tag } from 'ant-design-vue';

import {
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsOutboundCheckStatusOptions,
  getWmsOutboundPickStatusOptions,
  getWmsOutboundReceiverTypeOptions,
  getWmsOutboundStatusOptions,
  getWmsOutboundTypeOptions,
  getWmsOutboundDetailApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsOutboundOrderDTO>(null);

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const receiverTypeOptions = ref<{ code: string; name: string }[]>([]);
const pickStatusOptions = ref<{ code: string; name: string }[]>([]);
const checkStatusOptions = ref<{ code: string; name: string }[]>([]);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);

const itemColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 180 },
  { dataIndex: 'batchNo', key: 'batchNo', title: '指定批次', width: 120 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '指定效期', width: 120 },
  { dataIndex: 'planQty', key: 'planQty', title: '计划数量', width: 110 },
  { dataIndex: 'pickedQty', key: 'pickedQty', title: '已拣', width: 100 },
  { dataIndex: 'checkedQty', key: 'checkedQty', title: '已复核', width: 100 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 140 },
];

const pickTaskColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '任务号', width: 170 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  {
    dataIndex: 'locationCode',
    key: 'locationCode',
    title: '拣货库位',
    width: 120,
  },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'pickQty', key: 'pickQty', title: '应拣', width: 100 },
  { dataIndex: 'pickedQty', key: 'pickedQty', title: '已拣', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'operator', key: 'operator', title: '拣货人', width: 100 },
];

const checkTaskColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '任务号', width: 170 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'checkQty', key: 'checkQty', title: '应复核', width: 100 },
  { dataIndex: 'checkedQty', key: 'checkedQty', title: '已复核', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'operator', key: 'operator', title: '复核人', width: 100 },
];

const recordColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '流水单号', width: 170 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 100 },
  { dataIndex: 'changeQty', key: 'changeQty', title: '数量', width: 100 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'locationCode', key: 'locationCode', title: '库位', width: 130 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 170 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusText(status?: WmsOutboundStatus) {
  return optionText(statusOptions.value, status);
}

function statusColor(status?: WmsOutboundStatus) {
  if (status === 'COMPLETED') return 'success';
  if (status === 'CANCELLED') return 'error';
  if (status === 'SHIPPED') return 'purple';
  if (status === 'CHECKED') return 'cyan';
  if (status === 'PICKING') return 'processing';
  if (status === 'ALLOCATED') return 'blue';
  return 'default';
}

function taskStatusColor(
  status?: WmsOutboundPickStatus | WmsOutboundCheckStatus,
) {
  if (status === 'PICKED' || status === 'PASSED') return 'success';
  if (status === 'CANCELLED' || status === 'FAILED') return 'error';
  if (status === 'PICKING' || status === 'CHECKING') return 'processing';
  return 'default';
}

function directionColor(direction?: WmsCoreStockDirection) {
  if (direction === 'IN') return 'blue';
  if (direction === 'OUT') return 'orange';
  return 'default';
}

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    if (id === undefined || !Number.isInteger(id) || id <= 0) return;
    loading.value = true;
    try {
      detailData.value = await getWmsOutboundDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsOutboundTypeOptions()
  .then((list) => {
    typeOptions.value = list;
  })
  .catch(() => {
    typeOptions.value = [];
  });
getWmsOutboundStatusOptions()
  .then((list) => {
    statusOptions.value = list;
  })
  .catch(() => {
    statusOptions.value = [];
  });
getWmsOutboundReceiverTypeOptions()
  .then((list) => {
    receiverTypeOptions.value = list;
  })
  .catch(() => {
    receiverTypeOptions.value = [];
  });
getWmsOutboundPickStatusOptions()
  .then((list) => {
    pickStatusOptions.value = list;
  })
  .catch(() => {
    pickStatusOptions.value = [];
  });
getWmsOutboundCheckStatusOptions()
  .then((list) => {
    checkStatusOptions.value = list;
  })
  .catch(() => {
    checkStatusOptions.value = [];
  });
getWmsCoreStockBizTypeOptions()
  .then((list) => {
    bizTypeOptions.value = list;
  })
  .catch(() => {
    bizTypeOptions.value = [];
  });
getWmsCoreStockDirectionOptions()
  .then((list) => {
    directionOptions.value = list;
  })
  .catch(() => {
    directionOptions.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">单据信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">出库单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">出库类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(typeOptions, detailData.outboundType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">计划发货时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.planDate) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.sourceOrderNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">出库仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">收货方</div>
            <div class="mt-1 break-all text-sm">
              {{
                [
                  optionText(receiverTypeOptions, detailData.receiverType),
                  detailData.receiverName,
                ]
                  .filter((item) => item && item !== '-')
                  .join(' / ') || '-'
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">波次 ID</div>
            <div class="mt-1 text-sm">{{ detailData.waveId ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">收货人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.consignee || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">收货人电话（脱敏）</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.consigneePhone || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">收货地址</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.deliveryAddress || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.remark || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">计划明细</span>
        </div>
        <Table
          :columns="itemColumns"
          :data-source="detailData.items ?? []"
          :pagination="false"
          :scroll="{ x: 960 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'skuName'">
              <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.skuCode || '' }}
              </div>
            </template>
            <template
              v-else-if="
                ['planQty', 'pickedQty', 'checkedQty'].includes(
                  column.key as string,
                )
              "
            >
              {{ fmtQty(record[column.key as 'planQty']) }}
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">拣货任务</span>
        </div>
        <Table
          :columns="pickTaskColumns"
          :data-source="detailData.pickTasks ?? []"
          :pagination="false"
          :scroll="{ x: 1100 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'skuName'">
              <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.skuCode || '' }}
              </div>
            </template>
            <template
              v-else-if="
                ['pickQty', 'pickedQty'].includes(column.key as string)
              "
            >
              {{ fmtQty(record[column.key as 'pickQty']) }}
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag :color="taskStatusColor(record.status)">
                {{ optionText(pickStatusOptions, record.status) }}
              </Tag>
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">复核任务</span>
        </div>
        <Table
          :columns="checkTaskColumns"
          :data-source="detailData.checkTasks ?? []"
          :pagination="false"
          :scroll="{ x: 980 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'skuName'">
              <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.skuCode || '' }}
              </div>
            </template>
            <template
              v-else-if="
                ['checkQty', 'checkedQty'].includes(column.key as string)
              "
            >
              {{ fmtQty(record[column.key as 'checkQty']) }}
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag :color="taskStatusColor(record.status)">
                {{ optionText(checkStatusOptions, record.status) }}
              </Tag>
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">执行流水</span>
        </div>
        <Table
          :columns="recordColumns"
          :data-source="detailData.stockRecords ?? []"
          :pagination="false"
          :scroll="{ x: 1180 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'bizType'">
              {{
                optionText(
                  bizTypeOptions,
                  record.bizType as WmsCoreStockBizType,
                )
              }}
            </template>
            <template v-else-if="column.key === 'direction'">
              <Tag :color="directionColor(record.direction)">
                {{
                  optionText(
                    directionOptions,
                    record.direction as WmsCoreStockDirection,
                  )
                }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'changeQty'">
              {{ fmtQty(record.changeQty) }}
            </template>
            <template v-else-if="column.key === 'skuName'">
              <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.skuCode || '' }}
              </div>
            </template>
            <template v-else-if="column.key === 'locationCode'">
              {{ record.locationCode || record.targetLocationCode || '-' }}
            </template>
            <template v-else-if="column.key === 'createTime'">
              {{ formatDateTime(record.createTime) }}
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.creator || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.modifier || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
