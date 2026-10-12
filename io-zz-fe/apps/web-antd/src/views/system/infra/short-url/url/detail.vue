<script setup lang="ts">
import type { ShortUrlDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin } from 'ant-design-vue';

import { getShortUrlDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | ShortUrlDTO>(null);
const loading = ref(false);

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getShortUrlDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('短链详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 业务信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">业务信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">规则编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.ruleCode || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">短码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.shortCode || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">原始路径</div>
            <div class="mt-1 break-all text-sm">{{ detailData.path || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">访问次数</div>
            <div class="mt-1 text-sm">{{ detailData.accessCount ?? 0 }}</div>
          </div>
        </div>
      </section>

      <!-- 时效信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">时效信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">开启时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.openTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关闭/过期时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.closeTime) }}</div>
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
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
