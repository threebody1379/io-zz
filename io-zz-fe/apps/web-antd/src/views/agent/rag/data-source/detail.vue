<script setup lang="ts">
import type { KnowledgeDataSourceDTO, KnowledgeDataSourceType, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getKnowledgeDataSourceDetailApi,
  getKnowledgeDataSourceStatusOptions,
  getKnowledgeDataSourceTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 数据源 ID */
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const detail = ref<null | KnowledgeDataSourceDTO>(null);
const loading = ref(false);

const statusText = computed(() => {
  const status = detail.value?.status;
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
});

function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function typeText(type?: KnowledgeDataSourceType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detail.value = null;
      return;
    }
    loading.value = true;
    try {
      detail.value = await getKnowledgeDataSourceDetailApi(id);
    } catch {
      detail.value = null;
      message.error('数据源详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getKnowledgeDataSourceStatusOptions().then((options) => {
  statusOptions.value = options;
});

getKnowledgeDataSourceTypeOptions().then((options) => {
  typeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detail">
      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">数据源名称</div>
            <div class="mt-1 break-all text-sm">{{ detail.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">数据源编码</div>
            <div class="mt-1 break-all text-sm">{{ detail.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1">
              <Tag>{{ typeText(detail.type) }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detail.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">访问地址</div>
            <div class="mt-1 break-all text-sm">{{ detail.url || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 连接凭证 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">连接凭证</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ detail.username || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">密码</div>
            <div class="mt-1 break-all text-sm">{{ detail.password ? '********' : '-' }}</div>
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
            <div class="mt-1 break-all text-sm">{{ detail.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detail.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detail.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detail.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </div>
    <div v-else class="py-8 text-center text-muted-foreground">未找到数据源信息</div>
  </Spin>
</template>
