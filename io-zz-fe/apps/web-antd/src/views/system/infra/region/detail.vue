<script setup lang="ts">
import type { RegionDTO, RegionStatus, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getRegionDetailApi, getRegionStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的区域 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
const detailData = ref<null | RegionDTO>(null);
const loading = ref(false);

/** 下拉选项 → 文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 状态 → 文本 */
function statusText(status?: RegionStatus) {
  return optionText(statusOptions.value, status);
}

/** 父级文本 */
const parentText = computed(() => {
  const parentId = detailData.value?.parentId;
  if (parentId === undefined || parentId === null || parentId === 0) {
    return '-';
  }
  return parentId;
});

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getRegionDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('行政区划详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getRegionStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">区域编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">区域名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">父级区域</div>
            <div class="mt-1 break-all text-sm">{{ parentText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">层级</div>
            <div class="mt-1 text-sm">{{ detailData.level ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">行政区划编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.districtCode || '-' }}</div>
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

      <!-- 地理信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">地理信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">经度</div>
            <div class="mt-1 break-all text-sm">{{ detailData.lng || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">纬度</div>
            <div class="mt-1 break-all text-sm">{{ detailData.lat || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">地理哈希</div>
            <div class="mt-1 break-all text-sm">{{ detailData.geoHash || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 系统信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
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
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
