<script setup lang="ts">
import type { UnitDimension, UnitDTO, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getUnitDetailApi, getUnitDimensionOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | UnitDTO>(null);
const loading = ref(false);
const dimensionOptions = ref<WebOption[]>([]);

/** 量纲 → 文本 */
function dimensionText(dimension?: UnitDimension) {
  return (
    dimensionOptions.value.find((item) => item.code === dimension)?.name ??
    dimension ??
    '-'
  );
}

/** 状态 → 文本 */
function statusText(status?: string) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getUnitDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('计量单位详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getUnitDimensionOptions().then((options) => {
  dimensionOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">基本信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">单位编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">单位名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">单位符号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.symbol || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">量纲</div>
          <div class="mt-1 break-all text-sm">
            {{ dimensionText(detailData.dimension) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">数量小数位</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.decimalPlaces ?? 0 }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">系统信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">创建人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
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
  </Spin>
</template>
