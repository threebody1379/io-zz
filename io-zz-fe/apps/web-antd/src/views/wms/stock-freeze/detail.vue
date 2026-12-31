<script setup lang="ts">
import type { WmsCoreFreezeStatus, WmsCoreStockFreezeDTO } from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreFreezeStatusOptions,
  getWmsCoreStockFreezeDetailApi,
} from '#/api';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsCoreStockFreezeDTO>(null);
const statusOptions = ref<{ code: string; name: string }[]>([]);

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function statusText(status?: WmsCoreFreezeStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

function statusColor(status?: WmsCoreFreezeStatus) {
  if (status === 'FREEZING') return 'processing';
  if (status === 'PARTIAL_RELEASED') return 'warning';
  if (status === 'RELEASED') return 'success';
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
      detailData.value = await getWmsCoreStockFreezeDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsCoreFreezeStatusOptions()
  .then((list) => {
    statusOptions.value = list;
  })
  .catch(() => {
    statusOptions.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 冻结单信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">冻结单信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">冻结单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">{{
                statusText(detailData.status)
              }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">LPN 编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.lpnCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">
              仓库 / 库位（冻结时快照）
            </div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }} /
              {{ detailData.locationCode || '-' }}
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
            <div class="text-xs text-muted-foreground">批次号 / 有效期至</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.batchNo || '-' }} /
              {{ detailData.expiryDate || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联业务单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.relatedOrderNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">解冻时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.releaseTime) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">冻结原因 / 备注</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.reason || '-' }}
              {{ detailData.remark ? `/ ${detailData.remark}` : '' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 数量信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">数量信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">冻结数量</div>
            <div class="mt-1 text-sm font-semibold">
              {{ fmt(detailData.freezeQty) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">已解冻数量</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.releasedQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">剩余冻结数量</div>
            <div class="mt-1 text-sm">
              {{
                fmt((detailData.freezeQty ?? 0) - (detailData.releasedQty ?? 0))
              }}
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
    </template>
  </Spin>
</template>
