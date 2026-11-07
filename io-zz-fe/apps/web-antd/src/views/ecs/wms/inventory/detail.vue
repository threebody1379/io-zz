<script setup lang="ts">
import type { WmsInventoryDTO } from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getWmsInventoryDetailApi } from '#/api';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsInventoryDTO>(null);

/** 状态 → 标签色 */
function statusColor(status?: WmsInventoryDTO['status']) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 状态 → 文本 */
function statusText(status?: WmsInventoryDTO['status']) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value == null ? '-' : Number(value).toFixed(3);
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getWmsInventoryDetailApi(id as number);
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
      <!-- 库存信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">库存信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">库存编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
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
            <div class="text-xs text-muted-foreground">商品SKU</div>
            <div class="mt-1 break-all text-sm">{{ detailData.skuName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">SKU编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.skuCode || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属仓库</div>
            <div class="mt-1 break-all text-sm">{{ detailData.warehouseName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属组织</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orgName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">可用数量</div>
            <div class="mt-1 break-all text-sm">{{ fmt(detailData.availableQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">锁定数量</div>
            <div class="mt-1 break-all text-sm">{{ fmt(detailData.lockedQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">总数量</div>
            <div class="mt-1 break-all text-sm">{{ fmt(detailData.totalQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">安全库存</div>
            <div class="mt-1 break-all text-sm">{{ fmt(detailData.safetyStock) }}</div>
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
            <div class="mt-1 break-all text-sm">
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
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
