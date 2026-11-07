<script setup lang="ts">
import type { WmsStockBizType, WmsStockDirection, WmsStockRecordDTO } from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getWmsStockBizTypeOptions, getWmsStockDirectionOptions, getWmsStockRecordDetailApi } from '#/api';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsStockRecordDTO>(null);

/** 业务类型下拉（用于文案） */
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
/** 方向下拉（用于文案） */
const directionOptions = ref<{ code: string; name: string }[]>([]);

/** 业务类型 → 文本 */
function bizTypeText(bizType?: WmsStockBizType) {
  return bizTypeOptions.value.find((item) => item.code === bizType)?.name ?? bizType ?? '-';
}

/** 方向 → 文本 + 颜色 */
function directionMeta(direction?: WmsStockDirection) {
  const meta = directionOptions.value.find((item) => item.code === direction);
  const color = direction === 'IN' ? 'blue' : direction === 'OUT' ? 'orange' : 'default';
  return { color, text: meta?.name ?? direction ?? '-' };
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
      detailData.value = await getWmsStockRecordDetailApi(id as number);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsStockBizTypeOptions().then((options) => {
  bizTypeOptions.value = options.map((item) => ({ code: item.code, name: item.name }));
});
getWmsStockDirectionOptions().then((options) => {
  directionOptions.value = options.map((item) => ({ code: item.code, name: item.name }));
});
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 变动信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">变动信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">流水单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 break-all text-sm">{{ bizTypeText(detailData.bizType) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">方向</div>
            <div class="mt-1">
              <Tag :color="directionMeta(detailData.direction).color">
                {{ directionMeta(detailData.direction).text }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">变动数量</div>
            <div class="mt-1 break-all text-sm">{{ fmt(detailData.changeQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">仓库</div>
            <div class="mt-1 break-all text-sm">{{ detailData.warehouseName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">商品SKU</div>
            <div class="mt-1 break-all text-sm">{{ detailData.skuName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">可用数量（变动前 → 后）</div>
            <div class="mt-1 break-all text-sm">
              {{ fmt(detailData.availableBefore) }} → {{ fmt(detailData.availableAfter) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">锁定数量（变动前 → 后）</div>
            <div class="mt-1 break-all text-sm">
              {{ fmt(detailData.lockedBefore) }} → {{ fmt(detailData.lockedAfter) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.relatedOrderNo || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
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
