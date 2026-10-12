<script setup lang="ts">
import type {
  ConfigDTO,
  ConfigStatus,
  ConfigType,
  WebOption,
} from '#/api';

import { onMounted, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getConfigDetailApi,
  getConfigStatusOptions,
  getConfigTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<ConfigDTO | null>(null);
const loading = ref(false);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function typeText(type?: ConfigType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function typeColor(type?: ConfigType) {
  return type === 'TREE' ? 'blue' : 'purple';
}

function statusText(status?: ConfigStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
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
      detailData.value = await getConfigDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('配置详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getConfigTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getConfigStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">服务名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.servername || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">结构类型</div>
            <div class="mt-1 text-sm">
              <Tag :color="typeColor(detailData.type)">{{ typeText(detailData.type) }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'default'">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">配置变更水位</div>
            <div class="mt-1 text-sm">
              {{ detailData.watermark ?? 0 }}
              <span class="ml-1 text-xs text-muted-foreground">每次其下配置项变更 +1</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm whitespace-pre-wrap">{{ detailData.remark || '-' }}</div>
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
