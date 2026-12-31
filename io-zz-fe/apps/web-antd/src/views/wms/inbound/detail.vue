<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreStockBizType,
  WmsCoreStockDirection,
  WmsInboundOrderDTO,
  WmsInboundStatus,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Table, Tag } from 'ant-design-vue';

import {
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsInboundDetailApi,
  getWmsInboundPartnerTypeOptions,
  getWmsInboundSourceOrderTypeOptions,
  getWmsInboundStatusOptions,
  getWmsInboundTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsInboundOrderDTO>(null);

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const sourceOrderTypeOptions = ref<{ code: string; name: string }[]>([]);
const partnerTypeOptions = ref<{ code: string; name: string }[]>([]);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);

const itemColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 180 },
  { dataIndex: 'batchNo', key: 'batchNo', title: '计划批次', width: 120 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '计划效期', width: 120 },
  { dataIndex: 'planQty', key: 'planQty', title: '计划数量', width: 110 },
  {
    dataIndex: 'receivedQty',
    key: 'receivedQty',
    title: '实收数量',
    width: 110,
  },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 140 },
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

function statusText(status?: WmsInboundStatus) {
  return optionText(statusOptions.value, status);
}

function statusColor(status?: WmsInboundStatus) {
  if (status === 'COMPLETED') return 'success';
  if (status === 'CANCELLED') return 'error';
  if (status === 'RECEIVING') return 'processing';
  if (status === 'ARRIVED') return 'blue';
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
      detailData.value = await getWmsInboundDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsInboundTypeOptions()
  .then((list) => {
    typeOptions.value = list;
  })
  .catch(() => {
    typeOptions.value = [];
  });
getWmsInboundStatusOptions()
  .then((list) => {
    statusOptions.value = list;
  })
  .catch(() => {
    statusOptions.value = [];
  });
getWmsInboundSourceOrderTypeOptions()
  .then((list) => {
    sourceOrderTypeOptions.value = list;
  })
  .catch(() => {
    sourceOrderTypeOptions.value = [];
  });
getWmsInboundPartnerTypeOptions()
  .then((list) => {
    partnerTypeOptions.value = list;
  })
  .catch(() => {
    partnerTypeOptions.value = [];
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
            <div class="text-xs text-muted-foreground">入库单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">入库类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(typeOptions, detailData.inboundType) }}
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
            <div class="text-xs text-muted-foreground">计划到货时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.planDate) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源单据</div>
            <div class="mt-1 break-all text-sm">
              {{
                optionText(sourceOrderTypeOptions, detailData.sourceOrderType)
              }}
              {{
                detailData.sourceOrderNo ? ` / ${detailData.sourceOrderNo}` : ''
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">目标仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">往来方</div>
            <div class="mt-1 break-all text-sm">
              {{
                [
                  optionText(partnerTypeOptions, detailData.partnerType),
                  detailData.partnerName,
                ]
                  .filter((item) => item && item !== '-')
                  .join(' / ') || '-'
              }}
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
          :scroll="{ x: 840 }"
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
            <template v-else-if="column.key === 'planQty'">
              {{ fmtQty(record.planQty) }}
            </template>
            <template v-else-if="column.key === 'receivedQty'">
              {{ fmtQty(record.receivedQty) }}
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
