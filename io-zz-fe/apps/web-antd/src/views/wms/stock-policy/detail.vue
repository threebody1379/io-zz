<script setup lang="ts">
import type { WmsCoreStockPolicyDTO } from '#/api';

import { ref, watch } from 'vue';

import { Spin } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getWmsCoreStockPolicyDetailApi } from '#/api';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsCoreStockPolicyDTO>(null);

function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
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
      detailData.value = await getWmsCoreStockPolicyDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">策略信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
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
            <div class="text-xs text-muted-foreground">安全库存</div>
            <div class="mt-1 text-sm font-semibold">
              {{ fmt(detailData.safetyStock) }}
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
