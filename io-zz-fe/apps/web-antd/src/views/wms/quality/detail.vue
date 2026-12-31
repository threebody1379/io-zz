<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreStockBizType,
  WmsCoreStockDirection,
  WmsQualityDispositionStatus,
  WmsQualityInspectionResult,
  WmsQualityResult,
  WmsQualityTaskDTO,
  WmsQualityTaskStatus,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getWmsCoreFreezeStatusOptions,
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsQualityCloseTypeOptions,
  getWmsQualityDetailApi,
  getWmsQualityDispositionStatusOptions,
  getWmsQualityDispositionTypeOptions,
  getWmsQualityInspectionResultOptions,
  getWmsQualityInspectionTypeOptions,
  getWmsQualityResultOptions,
  getWmsQualitySourceOptions,
  getWmsQualityStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const activeTab = ref('inspections');
const loading = ref(false);
const detailData = ref<null | WmsQualityTaskDTO>(null);

const sourceOptions = ref<{ code: string; name: string }[]>([]);
const resultOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const closeTypeOptions = ref<{ code: string; name: string }[]>([]);
const inspectionResultOptions = ref<{ code: string; name: string }[]>([]);
const inspectionTypeOptions = ref<{ code: string; name: string }[]>([]);
const dispositionTypeOptions = ref<{ code: string; name: string }[]>([]);
const dispositionStatusOptions = ref<{ code: string; name: string }[]>([]);
const freezeStatusOptions = ref<{ code: string; name: string }[]>([]);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);

const inspectionColumns: TableColumnsType = [
  { dataIndex: 'round', key: 'round', title: '轮次', width: 70 },
  { dataIndex: 'type', key: 'type', title: '检验类型', width: 110 },
  { dataIndex: 'result', key: 'result', title: '结论', width: 100 },
  { dataIndex: 'checkQty', key: 'checkQty', title: '送检量', width: 100 },
  { dataIndex: 'sampleQty', key: 'sampleQty', title: '抽检量', width: 100 },
  { dataIndex: 'passQty', key: 'passQty', title: '合格量', width: 100 },
  { dataIndex: 'failQty', key: 'failQty', title: '不合格量', width: 100 },
  { dataIndex: 'basis', key: 'basis', title: '检验依据', minWidth: 140 },
  { dataIndex: 'defectDesc', key: 'defectDesc', title: '不良描述', minWidth: 160 },
  { dataIndex: 'inspector', key: 'inspector', title: '检验人', width: 100 },
  { dataIndex: 'inspectTime', key: 'inspectTime', title: '检验时间', width: 170 },
];

const dispositionColumns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: 'ID', width: 70 },
  { dataIndex: 'type', key: 'type', title: '处置类型', width: 110 },
  { dataIndex: 'qty', key: 'qty', title: '处置数量', width: 100 },
  { dataIndex: 'status', key: 'status', title: '处置状态', width: 130 },
  { dataIndex: 'approvalResult', key: 'approvalResult', title: '审批结果', width: 100 },
  { dataIndex: 'reason', key: 'reason', title: '处置原因', minWidth: 180 },
  { dataIndex: 'relatedOrderNo', key: 'relatedOrderNo', title: '关联单号', width: 160 },
  { dataIndex: 'applicant', key: 'applicant', title: '申请人', width: 100 },
  { dataIndex: 'approver', key: 'approver', title: '审批人', width: 100 },
  { dataIndex: 'executeTime', key: 'executeTime', title: '执行时间', width: 170 },
];

const recordColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '流水单号', width: 170 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 100 },
  { dataIndex: 'changeQty', key: 'changeQty', title: '数量', width: 100 },
  { dataIndex: 'skuName', key: 'skuName', title: 'SKU', minWidth: 160 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 150 },
  { dataIndex: 'locationCode', key: 'locationCode', title: '库位', width: 130 },
  { dataIndex: 'freezeNo', key: 'freezeNo', title: '冻结单号', width: 170 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 170 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function resultColor(result?: WmsQualityInspectionResult | WmsQualityResult) {
  if (result === 'PASS') return 'success';
  if (result === 'FAIL') return 'error';
  if (result === 'PARTIAL') return 'orange';
  return 'default';
}

function statusColor(status?: WmsQualityTaskStatus) {
  if (status === 'PENDING') return 'blue';
  if (status === 'HOLD') return 'orange';
  if (status === 'DISPOSING') return 'processing';
  if (status === 'CLOSED') return 'success';
  return 'default';
}

function dispositionStatusColor(status?: WmsQualityDispositionStatus) {
  if (status === 'PENDING') return 'default';
  if (status === 'APPROVED') return 'blue';
  if (status === 'REJECTED' || status === 'CANCELLED') return 'error';
  if (status === 'EXECUTED') return 'success';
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

function remainingQty() {
  const freeze = detailData.value?.freeze;
  if (!freeze) return '-';
  return fmtQty(
    Math.max(
      0,
      Number(freeze.freezeQty ?? 0) - Number(freeze.releasedQty ?? 0),
    ),
  );
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    activeTab.value = 'inspections';
    if (id === undefined || !Number.isInteger(id) || id <= 0) return;
    loading.value = true;
    try {
      detailData.value = await getWmsQualityDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsQualitySourceOptions()
  .then((list) => {
    sourceOptions.value = list;
  })
  .catch(() => {
    sourceOptions.value = [];
  });
getWmsQualityResultOptions()
  .then((list) => {
    resultOptions.value = list;
  })
  .catch(() => {
    resultOptions.value = [];
  });
getWmsQualityStatusOptions()
  .then((list) => {
    statusOptions.value = list;
  })
  .catch(() => {
    statusOptions.value = [];
  });
getWmsQualityCloseTypeOptions()
  .then((list) => {
    closeTypeOptions.value = list;
  })
  .catch(() => {
    closeTypeOptions.value = [];
  });
getWmsQualityInspectionResultOptions()
  .then((list) => {
    inspectionResultOptions.value = list;
  })
  .catch(() => {
    inspectionResultOptions.value = [];
  });
getWmsQualityInspectionTypeOptions()
  .then((list) => {
    inspectionTypeOptions.value = list;
  })
  .catch(() => {
    inspectionTypeOptions.value = [];
  });
getWmsQualityDispositionTypeOptions()
  .then((list) => {
    dispositionTypeOptions.value = list;
  })
  .catch(() => {
    dispositionTypeOptions.value = [];
  });
getWmsQualityDispositionStatusOptions()
  .then((list) => {
    dispositionStatusOptions.value = list;
  })
  .catch(() => {
    dispositionStatusOptions.value = [];
  });
getWmsCoreFreezeStatusOptions()
  .then((list) => {
    freezeStatusOptions.value = list;
  })
  .catch(() => {
    freezeStatusOptions.value = [];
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
          <span class="text-sm font-semibold">任务信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">质检任务号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">质检来源</div>
            <div class="mt-1 text-sm">
              {{ optionText(sourceOptions, detailData.sourceType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.sourceNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">质检仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">LPN</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.lpnCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">SKU</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.skuName || detailData.skuCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">待检数量</div>
            <div class="mt-1 text-sm">{{ fmtQty(detailData.checkQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">流程状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">检验轮次</div>
            <div class="mt-1 text-sm">第 {{ detailData.round ?? 0 }} 轮</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最新结论</div>
            <div class="mt-1">
              <Tag :color="resultColor(detailData.result)">
                {{ optionText(resultOptions, detailData.result) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">结案方式</div>
            <div class="mt-1 text-sm">
              {{ optionText(closeTypeOptions, detailData.closeType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">质检人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.inspector || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">质检时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.inspectTime) }}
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
        <Tabs.TabPane key="inspections" tab="检验记录">
          <Table
            :columns="inspectionColumns"
            :data-source="detailData.inspections ?? []"
            :pagination="false"
            :scroll="{ x: 1500 }"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'round'">
                第 {{ record.round }} 轮
              </template>
              <template v-else-if="column.key === 'type'">
                {{ optionText(inspectionTypeOptions, record.type) }}
              </template>
              <template v-else-if="column.key === 'result'">
                <Tag :color="resultColor(record.result)">
                  {{ optionText(inspectionResultOptions, record.result) }}
                </Tag>
              </template>
              <template v-else-if="['checkQty', 'sampleQty', 'passQty', 'failQty'].includes(column.key as string)">
                {{ fmtQty(record[column.key as string]) }}
              </template>
              <template v-else-if="column.key === 'inspectTime'">
                {{ formatDateTime(record.inspectTime) }}
              </template>
            </template>
          </Table>
          <div
            v-if="!(detailData.inspections ?? []).length"
            class="py-6 text-center text-sm text-text-tertiary"
          >
            暂无检验记录
          </div>
        </Tabs.TabPane>

        <Tabs.TabPane key="dispositions" tab="处置记录">
          <Table
            :columns="dispositionColumns"
            :data-source="detailData.dispositions ?? []"
            :pagination="false"
            :scroll="{ x: 1500 }"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'type'">
                {{ optionText(dispositionTypeOptions, record.type) }}
              </template>
              <template v-else-if="column.key === 'status'">
                <Tag :color="dispositionStatusColor(record.status)">
                  {{ optionText(dispositionStatusOptions, record.status) }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'qty'">
                {{ fmtQty(record.qty) }}
              </template>
              <template v-else-if="column.key === 'approvalResult'">
                {{ record.approvalResult || '-' }}
              </template>
              <template v-else-if="column.key === 'executeTime'">
                {{ formatDateTime(record.executeTime) }}
              </template>
            </template>
          </Table>
          <div
            v-if="!(detailData.dispositions ?? []).length"
            class="py-6 text-center text-sm text-text-tertiary"
          >
            暂无处置记录
          </div>
        </Tabs.TabPane>

        <Tabs.TabPane key="freeze" tab="冻结单">
          <div v-if="detailData.freeze">
            <div class="grid grid-cols-2 gap-x-6 gap-y-4">
              <div>
                <div class="text-xs text-muted-foreground">冻结单号</div>
                <div class="mt-1 break-all text-sm">
                  {{ detailData.freeze.code || '-' }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">冻结状态</div>
                <div class="mt-1 text-sm">
                  {{
                    optionText(
                      freezeStatusOptions,
                      detailData.freeze.status,
                    )
                  }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">冻结数量</div>
                <div class="mt-1 text-sm">
                  {{ fmtQty(detailData.freeze.freezeQty) }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">已解冻数量</div>
                <div class="mt-1 text-sm">
                  {{ fmtQty(detailData.freeze.releasedQty) }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">剩余冻结量</div>
                <div class="mt-1 text-sm">{{ remainingQty() }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">冻结库位</div>
                <div class="mt-1 break-all text-sm">
                  {{ detailData.freeze.locationCode || '-' }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">冻结原因</div>
                <div class="mt-1 break-all text-sm">
                  {{ detailData.freeze.reason || '-' }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">关联业务单号</div>
                <div class="mt-1 break-all text-sm">
                  {{ detailData.freeze.relatedOrderNo || '-' }}
                </div>
              </div>
            </div>
          </div>
          <div v-else class="py-6 text-center text-sm text-text-tertiary">
            未生成冻结单
          </div>
        </Tabs.TabPane>

        <Tabs.TabPane key="stockRecords" tab="执行流水">
          <Table
            :columns="recordColumns"
            :data-source="detailData.stockRecords ?? []"
            :pagination="false"
            :scroll="{ x: 1280 }"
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
