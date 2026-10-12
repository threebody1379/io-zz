<script setup lang="ts">
import type {
  EnableStatus,
  ProviderModelDTO,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getProviderModelFeatureOptions,
  getProviderModelDetailApi,
  getProviderModelTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const detailData = ref<null | ProviderModelDTO>(null);
const loading = ref(false);

const typeText = computed(() => {
  const type = detailData.value?.type;
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
});

const statusText = computed(() => {
  const status = detailData.value?.status;
  return status === 'ENABLE' ? '启用' : status === 'DISABLE' ? '禁用' : '-';
});

const featuresText = computed(() => {
  const list = detailData.value?.features ?? [];
  if (!list.length) {
    return '无';
  }
  return list
    .map((item) => featureOptions.value.find((o) => o.code === item)?.name ?? item)
    .join('、');
});

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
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
      detailData.value = await getProviderModelDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('模型详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getProviderModelTypeOptions().then((options) => {
  typeOptions.value = options;
});
getProviderModelFeatureOptions().then((options) => {
  featureOptions.value = options;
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
            <div class="text-xs text-muted-foreground">模型名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">模型编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1 break-all text-sm">{{ typeText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">默认温度</div>
            <div class="mt-1 break-all text-sm">{{ detailData.defaultTemperature ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">默认 Top-P</div>
            <div class="mt-1 break-all text-sm">{{ detailData.defaultTopP ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最大上下文</div>
            <div class="mt-1 break-all text-sm">{{ detailData.maxContextTokens ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">权重</div>
            <div class="mt-1 break-all text-sm">{{ detailData.weight ?? '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">能力特性</div>
            <div class="mt-1 flex flex-wrap items-center gap-1">
              {{ featuresText }}
            </div>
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
