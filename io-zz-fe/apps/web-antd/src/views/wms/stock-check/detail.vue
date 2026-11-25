<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsStockCheckDTO,
  WmsStockCheckItemDiffDTO,
  WmsStockCheckStatus,
} from '#/api';

import { onMounted, ref, watch } from 'vue';

import { Spin, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsStockCheckDetailApi,
  getWmsStockCheckDiffApi,
  getWmsStockCheckScopeTypeOptions,
  getWmsStockCheckStatusOptions,
  getWmsStockCheckTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const activeTab = ref('diffs');
const loading = ref(false);
const detailData = ref<null | WmsStockCheckDTO>(null);
const diffs = ref<WmsStockCheckItemDiffDTO[]>([]);

const checkTypeOptions = ref<{ code: string; name: string }[]>([]);
const scopeTypeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);

const diffColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 70 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  { dataIndex: 'locationCode', key: 'locationCode', title: '库位', width: 130 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'bookQty', key: 'bookQty', title: '账面数量', width: 110 },
  { dataIndex: 'actualQty', key: 'actualQty', title: '实盘数量', width: 110 },
  { dataIndex: 'recheckQty', key: 'recheckQty', title: '复盘数量', width: 110 },
  {
    dataIndex: 'physicalQty',
    key: 'physicalQty',
    title: '最终实盘',
    width: 110,
  },
  { dataIndex: 'diffQty', key: 'diffQty', title: '差异', width: 100 },
  { dataIndex: 'lpnVersion', key: 'lpnVersion', title: 'LPN版本', width: 90 },
];

const recordColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '流水单号', width: 170 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 100 },
  { dataIndex: 'changeQty', key: 'changeQty', title: '数量', width: 100 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'locationCode', key: 'locationCode', title: '库位', width: 130 },
  { dataIndex: 'reason', key: 'reason', title: '原因', minWidth: 140 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 170 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function statusColor(status?: WmsStockCheckStatus) {
  if (status === 'CREATED') return 'blue';
  if (status === 'COUNTING') return 'processing';
  if (status === 'RECOUNTING') return 'orange';
  if (status === 'CONFIRMED') return 'cyan';
  if (status === 'COMPLETED') return 'success';
  return 'default';
}

function diffColor(value?: null | number) {
  if (value === undefined || value === null || Number(value) === 0) {
    return 'text-sm';
  }
  return Number(value) > 0 ? 'text-sm text-green-600' : 'text-sm text-red-600';
}

function scopeText() {
  const type = optionText(scopeTypeOptions.value, detailData.value?.scopeType);
  return detailData.value?.scopeId
    ? `${type} · #${detailData.value.scopeId}`
    : type;
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    diffs.value = [];
    activeTab.value = 'diffs';
    if (id === undefined || !Number.isInteger(id) || id <= 0) return;
    loading.value = true;
    try {
      const [detail, diffRows] = await Promise.all([
        getWmsStockCheckDetailApi(id),
        getWmsStockCheckDiffApi(id).catch(() => []),
      ]);
      detailData.value = detail;
      diffs.value = diffRows;
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getWmsStockCheckTypeOptions()
    .then((list) => {
      checkTypeOptions.value = list;
    })
    .catch(() => {
      checkTypeOptions.value = [];
    });
  getWmsStockCheckScopeTypeOptions()
    .then((list) => {
      scopeTypeOptions.value = list;
    })
    .catch(() => {
      scopeTypeOptions.value = [];
    });
  getWmsStockCheckStatusOptions()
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
            <div class="text-xs text-muted-foreground">盘点单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">盘点类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(checkTypeOptions, detailData.checkType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">盘点范围</div>
            <div class="mt-1 text-sm">
              {{ scopeText() }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">盘点仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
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
            <div class="text-xs text-muted-foreground">是否复盘</div>
            <div class="mt-1 text-sm">
              {{ detailData.recheckFlag ? '是' : '否' }}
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
        <Tabs.TabPane key="diffs" tab="实时差异">
          <Table
            :columns="diffColumns"
            :data-source="diffs"
            :pagination="false"
            :scroll="{ x: 1200 }"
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
                  [
                    'bookQty',
                    'actualQty',
                    'recheckQty',
                    'physicalQty',
                  ].includes(column.key as string)
                "
              >
                {{ fmtQty(record[column.key as string]) }}
              </template>
              <template v-else-if="column.key === 'diffQty'">
                <span :class="diffColor(record.diffQty)">
                  {{ fmtQty(record.diffQty) }}
                </span>
              </template>
            </template>
          </Table>
          <div
            v-if="!diffs.length"
            class="py-6 text-center text-sm text-text-tertiary"
          >
            暂无盘点明细
          </div>
          <div class="mt-2 text-xs text-text-tertiary">
            账面数量取 LPN 实时数量；差异 = 最终实盘数量 -
            账面数量，正数盘盈、负数盘亏。
          </div>
        </Tabs.TabPane>

        <Tabs.TabPane key="records" tab="调整流水">
          <Table
            :columns="recordColumns"
            :data-source="detailData.stockRecords ?? []"
            :pagination="false"
            :scroll="{ x: 1300 }"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'bizType'">
                {{ optionText(bizTypeOptions, record.bizType) }}
              </template>
              <template v-else-if="column.key === 'direction'">
                <Tag>
                  {{ optionText(directionOptions, record.direction) }}
                </Tag>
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
            暂无调整流水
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
