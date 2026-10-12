<script setup lang="ts">
import type { KnowledgeCollectionDTO, KnowledgeDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getKnowledgeCollectionDetailApi,
  getKnowledgeCollectionDistanceOptions,
  getKnowledgeCollectionStatusOptions,
  getKnowledgeDataSourceListApi,
  getKnowledgeListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 集合 ID */
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
const distanceOptions = ref<WebOption[]>([]);
const knowledgeMap = ref<Map<number, string>>(new Map());
/** 向量数据源 ID → 名称 */
const dataSourceMap = ref<Map<number, string>>(new Map());
const detail = ref<KnowledgeCollectionDTO | null>(null);
const loading = ref(false);

const statusText = computed(() => {
  const status = detail.value?.status;
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
});

const distanceText = computed(() => {
  const distance = detail.value?.distance;
  return distanceOptions.value.find((item) => item.code === distance)?.name ?? distance ?? '-';
});

function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function knowledgeName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return knowledgeMap.value.get(id) ?? `（${id}）`;
}

function dataSourceName(id?: number): string {
  if (id === undefined) {
    return '-';
  }
  return dataSourceMap.value.get(id) ?? `（${id}）`;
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
      detail.value = await getKnowledgeCollectionDetailApi(id);
    } catch {
      detail.value = null;
      message.error('集合详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getKnowledgeCollectionStatusOptions().then((options) => {
  statusOptions.value = options;
});

getKnowledgeCollectionDistanceOptions().then((options) => {
  distanceOptions.value = options;
});

getKnowledgeListApi().then((list: KnowledgeDTO[]) => {
  knowledgeMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
});

getKnowledgeDataSourceListApi().then((list) => {
  dataSourceMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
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
            <div class="text-xs text-muted-foreground">集合名称</div>
            <div class="mt-1 break-all text-sm">{{ detail.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属知识库</div>
            <div class="mt-1 break-all text-sm">{{ knowledgeName(detail.knowledgeId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detail.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">向量数据源</div>
            <div class="mt-1 break-all text-sm">{{ dataSourceName(detail.knowledgeDataSourceId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">向量维度</div>
            <div class="mt-1 break-all text-sm">{{ detail.embeddingDim ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">距离度量方式</div>
            <div class="mt-1 break-all text-sm">{{ distanceText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">标签</div>
            <div v-if="detail.tags?.length" class="mt-1 flex flex-wrap gap-1">
              <Tag v-for="tag in detail.tags" :key="tag" :bordered="false">{{ tag }}</Tag>
            </div>
            <div v-else class="mt-1 text-sm">-</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">描述</div>
            <div class="mt-1 whitespace-pre-wrap break-all text-sm">{{ detail.description || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 关联文档 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">关联文档</span>
        </div>
        <div v-if="detail.documents?.length" class="flex flex-col gap-1">
          <span v-for="item in detail.documents" :key="item.id" class="text-sm">
            {{ item.title || `（${item.id}）` }}
          </span>
        </div>
        <div v-else class="text-sm text-muted-foreground">未关联文档</div>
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
    <div v-else class="py-8 text-center text-muted-foreground">未找到集合信息</div>
  </Spin>
</template>
