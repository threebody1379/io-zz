<script setup lang="ts">
import type {
  EnableStatus,
  WmsCoreLocationDTO,
  WmsCoreLocationType,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreLocationDetailApi,
  getWmsCoreLocationTypeOptions,
} from '#/api';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsCoreLocationDTO>(null);
const typeOptions = ref<{ code: string; name: string }[]>([]);

function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function typeText(type?: WmsCoreLocationType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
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
      detailData.value = await getWmsCoreLocationDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsCoreLocationTypeOptions()
  .then((list) => {
    typeOptions.value = list;
  })
  .catch(() => {
    typeOptions.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 库位信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">库位信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">库位编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">库位名称</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.name || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">库区</div>
            <div class="mt-1 break-all text-sm">
              {{
                detailData.zoneName ||
                detailData.zoneCode ||
                (detailData.zoneId ? String(detailData.zoneId) : '-')
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">库位类型</div>
            <div class="mt-1 text-sm">{{ typeText(detailData.type) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag
                :color="detailData.status === 'ENABLE' ? 'success' : 'error'"
              >
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">巷道 / 货架 / 层</div>
            <div class="mt-1 break-all text-sm">
              {{
                [detailData.aisle, detailData.rack, detailData.level]
                  .filter(Boolean)
                  .join(' / ') || '-'
              }}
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

      <!-- 容量信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">容量信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">
              件数容量上限（0/空表示不限）
            </div>
            <div class="mt-1 text-sm">{{ fmt(detailData.capacityQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">承重上限（kg）</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.capacityWeight) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">容积上限（cm³）</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.capacityVolume) }}</div>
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
