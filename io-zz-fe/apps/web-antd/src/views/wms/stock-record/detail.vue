<script setup lang="ts">
import type {
  WmsCoreSourceType,
  WmsCoreStockBizType,
  WmsCoreStockDirection,
  WmsCoreStockRecordDTO,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreSourceTypeOptions,
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsCoreStockRecordDetailApi,
} from '#/api';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsCoreStockRecordDTO>(null);
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);
const sourceTypeOptions = ref<{ code: string; name: string }[]>([]);

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function bizTypeText(code?: WmsCoreStockBizType) {
  return optionText(bizTypeOptions.value, code);
}

function directionText(code?: WmsCoreStockDirection) {
  return optionText(directionOptions.value, code);
}

function sourceTypeText(code?: WmsCoreSourceType) {
  return optionText(sourceTypeOptions.value, code);
}

/** 方向 → 标签色 */
function directionColor(code?: WmsCoreStockDirection) {
  if (code === 'IN') return 'blue';
  if (code === 'OUT') return 'orange';
  return 'default';
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getWmsCoreStockRecordDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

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
getWmsCoreSourceTypeOptions()
  .then((list) => {
    sourceTypeOptions.value = list;
  })
  .catch(() => {
    sourceTypeOptions.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 流水信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">流水信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">流水单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 text-sm">
              {{ bizTypeText(detailData.bizType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">变动方向</div>
            <div class="mt-1">
              <Tag :color="directionColor(detailData.direction)">
                {{ directionText(detailData.direction) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">变动数量</div>
            <div class="mt-1 text-sm font-semibold">
              {{ fmt(detailData.changeQty) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">库位 / 目标库位</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.locationCode || '-' }}
              {{
                detailData.targetLocationCode
                  ? ` → ${detailData.targetLocationCode}`
                  : ''
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">LPN 编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.lpnCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">SKU</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.skuName || '-' }}
              {{ detailData.skuCode ? `(${detailData.skuCode})` : '' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">批次号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.batchNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">生产日期 / 有效期至</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.productionDate || '-' }} /
              {{ detailData.expiryDate || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源类型 / 来源单据</div>
            <div class="mt-1 break-all text-sm">
              {{ sourceTypeText(detailData.sourceType) }}
              {{ detailData.sourceId ? `/ ${detailData.sourceId}` : '' }}
              {{
                detailData.sourceItemId ? `/ ${detailData.sourceItemId}` : ''
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联业务单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.relatedOrderNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">冻结单</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.freezeNo || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">业务原因 / 备注</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.reason || '-' }}
              {{ detailData.remark ? `/ ${detailData.remark}` : '' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 数量快照（审计用） -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">LPN 数量快照</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">可用数量（前 → 后）</div>
            <div class="mt-1 text-sm">
              {{ fmt(detailData.quantitySnapshot?.lpn?.availableBefore) }} →
              {{ fmt(detailData.quantitySnapshot?.lpn?.availableAfter) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">锁定数量（前 → 后）</div>
            <div class="mt-1 text-sm">
              {{ fmt(detailData.quantitySnapshot?.lpn?.lockedBefore) }} →
              {{ fmt(detailData.quantitySnapshot?.lpn?.lockedAfter) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">冻结数量（前 → 后）</div>
            <div class="mt-1 text-sm">
              {{ fmt(detailData.quantitySnapshot?.lpn?.frozenBefore) }} →
              {{ fmt(detailData.quantitySnapshot?.lpn?.frozenAfter) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">总数量（前 → 后）</div>
            <div class="mt-1 text-sm">
              {{ fmt(detailData.quantitySnapshot?.lpn?.totalBefore) }} →
              {{ fmt(detailData.quantitySnapshot?.lpn?.totalAfter) }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 系统信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">操作人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.creator || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">操作时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
