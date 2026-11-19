<script setup lang="ts">
import type { EnableStatus, SupplierCategoryDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin } from 'ant-design-vue';

import { getSupplierCategoryDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<SupplierCategoryDTO | null>(null);
const loading = ref(false);

function statusText(status?: EnableStatus) {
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
      detailData.value = await getSupplierCategoryDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('供应商分类详情加载失败');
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
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">分类名称</div>
            <div class="text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">分类编码</div>
            <div class="text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">上级分类ID</div>
            <div class="text-sm">{{ detailData.parentId ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="text-sm">{{ statusText(detailData.status) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">祖先路径</div>
            <div class="text-sm break-all">{{ detailData.idPath || '-' }}</div>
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
            <div class="text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </template>
    <div v-else class="py-10 text-center text-sm text-muted-foreground">
      暂无分类详情
    </div>
  </Spin>
</template>
