<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreStockBizType,
  WmsCoreStockDirection,
  WmsQualityResult,
  WmsQualityTaskDTO,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getWmsCoreFreezeStatusOptions,
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsQualityDetailApi,
  getWmsQualityResultOptions,
  getWmsQualitySourceOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const activeTab = ref('freeze');
const loading = ref(false);
const detailData = ref<null | WmsQualityTaskDTO>(null);

const sourceOptions = ref<{ code: string; name: string }[]>([]);
const resultOptions = ref<{ code: string; name: string }[]>([]);
const freezeStatusOptions = ref<{ code: string; name: string }[]>([]);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);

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

function resultColor(result?: WmsQualityResult) {
  if (result === 'PASS') return 'success';
  if (result === 'FAIL') return 'error';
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
    activeTab.value = 'freeze';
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
            <div class="text-xs text-muted-foreground">判定结果</div>
            <div class="mt-1">
              <Tag :color="resultColor(detailData.result)">
                {{ optionText(resultOptions, detailData.result) }}
              </Tag>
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
