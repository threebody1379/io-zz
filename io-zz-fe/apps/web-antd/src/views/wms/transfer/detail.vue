<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { WmsTransferDTO, WmsTransferStatus } from '#/api';

import { onMounted, ref, watch } from 'vue';

import { Spin, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsTransferDetailApi,
  getWmsTransferStatusOptions,
  getWmsTransferTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const activeTab = ref('items');
const loading = ref(false);
const detailData = ref<null | WmsTransferDTO>(null);

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);

const itemColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 70 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 170 },
  { dataIndex: 'batchNo', key: 'batchNo', title: '批次', width: 120 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '效期', width: 120 },
  { dataIndex: 'planQty', key: 'planQty', title: '计划量', width: 100 },
  { dataIndex: 'shippedQty', key: 'shippedQty', title: '实发', width: 100 },
  { dataIndex: 'receivedQty', key: 'receivedQty', title: '实收', width: 100 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 140 },
];

const recordColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '流水单号', width: 170 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 120 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 100 },
  { dataIndex: 'changeQty', key: 'changeQty', title: '数量', width: 100 },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '仓库',
    width: 130,
  },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 150 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'locationCode', key: 'locationCode', title: '库位', width: 120 },
  {
    dataIndex: 'targetLocationCode',
    key: 'targetLocationCode',
    title: '目标库位',
    width: 120,
  },
  { dataIndex: 'reason', key: 'reason', title: '原因', width: 110 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 170 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function statusColor(status?: WmsTransferStatus) {
  if (status === 'CREATED') return 'blue';
  if (status === 'SHIPPED') return 'processing';
  if (status === 'IN_TRANSIT') return 'orange';
  if (status === 'RECEIVED') return 'cyan';
  if (status === 'COMPLETED') return 'success';
  return 'default';
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    activeTab.value = 'items';
    if (id === undefined || !Number.isInteger(id) || id <= 0) return;
    loading.value = true;
    try {
      detailData.value = await getWmsTransferDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getWmsTransferTypeOptions()
    .then((list) => {
      typeOptions.value = list;
    })
    .catch(() => {
      typeOptions.value = [];
    });
  getWmsTransferStatusOptions()
    .then((list) => {
      statusOptions.value = list;
    })
    .catch(() => {
      statusOptions.value = [];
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
            <div class="text-xs text-muted-foreground">调拨单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">调拨类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(typeOptions, detailData.transferType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">调出仓</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.fromWarehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">调入仓</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.toWarehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">单据状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.sourceOrderNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">计划发运时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.planDate) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">调出 / 调入确认</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.shipTime) }} /
              {{ formatDateTime(detailData.receiveTime) }}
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

      <Tabs v-model:active-key="activeTab">
        <Tabs.TabPane key="items" tab="计划明细">
          <Table
            :columns="itemColumns"
            :data-source="detailData.items ?? []"
            :pagination="false"
            :scroll="{ x: 1120 }"
            row-key="id"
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
                  ['planQty', 'shippedQty', 'receivedQty'].includes(
                    column.key as string,
                  )
                "
              >
                {{ fmtQty(record[column.key as string]) }}
              </template>
            </template>
          </Table>
          <div
            v-if="!(detailData.items ?? []).length"
            class="py-6 text-center text-sm text-text-tertiary"
          >
            暂无计划明细
          </div>
          <div class="mt-2 text-xs text-text-tertiary">
            实发 / 实收为作业进度；库存真源以 LPN 与库存流水为准。
          </div>
        </Tabs.TabPane>

        <Tabs.TabPane key="records" tab="调拨流水">
          <Table
            :columns="recordColumns"
            :data-source="detailData.stockRecords ?? []"
            :pagination="false"
            :scroll="{ x: 1600 }"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'bizType'">
                {{ optionText(bizTypeOptions, record.bizType) }}
              </template>
              <template v-else-if="column.key === 'direction'">
                <Tag>{{ optionText(directionOptions, record.direction) }}</Tag>
              </template>
              <template v-else-if="column.key === 'changeQty'">
                {{ fmtQty(record.changeQty) }}
              </template>
              <template v-else-if="column.key === 'createTime'">
                {{ formatDateTime(record.createTime) }}
              </template>
            </template>
          </Table>
          <div
            v-if="!(detailData.stockRecords ?? []).length"
            class="py-6 text-center text-sm text-text-tertiary"
          >
            暂无调拨流水
          </div>
        </Tabs.TabPane>
      </Tabs>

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
