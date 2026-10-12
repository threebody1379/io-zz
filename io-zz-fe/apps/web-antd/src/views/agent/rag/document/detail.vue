<script setup lang="ts">
import type {
  KnowledgeCollectionDTO,
  KnowledgeDocumentChunkStrategy,
  KnowledgeDocumentDTO,
  KnowledgeDocumentParserType,
  KnowledgeDocumentProcessingStatus,
  KnowledgeDTO,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getKnowledgeCollectionListApi,
  getKnowledgeDocumentChunkStrategyOptions,
  getKnowledgeDocumentDetailApi,
  getKnowledgeDocumentParserTypeOptions,
  getKnowledgeDocumentProcessingStatusOptions,
  getKnowledgeDocumentStatusOptions,
  getKnowledgeListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 文档 ID */
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
/** 处理状态字典（PENDING / PROCESSING / PROCESSED / FAILED） */
const processingStatusOptions = ref<WebOption[]>([]);
/** 解析器类型字典（TIKA / DOCLING，前端内置） */
const parserTypeOptions = getKnowledgeDocumentParserTypeOptions();
/** 分片策略字典（前端内置） */
const chunkStrategyOptions = getKnowledgeDocumentChunkStrategyOptions();
const knowledgeMap = ref<Map<number, string>>(new Map());
const collectionMap = ref<Map<number, string>>(new Map());
const detail = ref<null | KnowledgeDocumentDTO>(null);
const loading = ref(false);

const statusText = computed(() => {
  const status = detail.value?.status;
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
});

/** 处理状态文案（web-options processingStatuses） */
const processingStatusText = computed(() => {
  const status = detail.value?.processingStatus;
  return (
    processingStatusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
});

/** 解析器类型文案 */
const parserTypeText = computed(
  () =>
    parserTypeOptions.find((item) => item.code === detail.value?.parserType)?.name ??
    detail.value?.parserType ??
    '-',
);

/** 分片策略文案 */
const chunkStrategyText = computed(() => {
  const strategy = detail.value?.chunkStrategy;
  return (
    chunkStrategyOptions.find((item) => item.code === strategy)?.name ?? strategy ?? '-'
  );
});

/** 片长/重叠单位：TOKEN 策略按 Token 计，其余按字符计 */
const chunkUnit = computed(() =>
  (detail.value?.chunkStrategy as KnowledgeDocumentChunkStrategy) === 'TOKEN' ? 'Token' : '字符',
);

/** 是否 Docling 远端解析（决定是否展示解析参数明细） */
const isDocling = computed(
  () => (detail.value?.parserType as KnowledgeDocumentParserType) === 'DOCLING',
);

function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : 'default';
}

/** 处理状态标签配色 */
function processingStatusColor(status?: KnowledgeDocumentProcessingStatus) {
  switch (status) {
    case 'FAILED': {
      return 'error';
    }
    case 'PENDING': {
      return 'default';
    }
    case 'PROCESSED': {
      return 'success';
    }
    case 'PROCESSING': {
      return 'processing';
    }
    default: {
      return 'default';
    }
  }
}

function knowledgeName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return knowledgeMap.value.get(id) ?? `（${id}）`;
}

function collectionName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return collectionMap.value.get(id) ?? `（${id}）`;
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
      detail.value = await getKnowledgeDocumentDetailApi(id);
    } catch {
      detail.value = null;
      message.error('文档详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getKnowledgeDocumentStatusOptions().then((options) => {
  statusOptions.value = options;
});

getKnowledgeDocumentProcessingStatusOptions().then((options) => {
  processingStatusOptions.value = options;
});

getKnowledgeListApi().then((list: KnowledgeDTO[]) => {
  knowledgeMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
});

getKnowledgeCollectionListApi().then((list: KnowledgeCollectionDTO[]) => {
  collectionMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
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
            <div class="text-xs text-muted-foreground">文档标题</div>
            <div class="mt-1 break-all text-sm">{{ detail.title || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detail.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">处理状态</div>
            <div class="mt-1">
              <Tag :color="processingStatusColor(detail.processingStatus)">
                {{ processingStatusText }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属知识库</div>
            <div class="mt-1 break-all text-sm">{{ knowledgeName(detail.knowledgeId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属集合</div>
            <div class="mt-1 break-all text-sm">{{ collectionName(detail.knowledgeCollectionId) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">文件地址</div>
            <div class="mt-1 break-all text-sm">{{ detail.fileUrl || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 内容信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">内容信息</span>
        </div>
        <div class="grid grid-cols-1 gap-x-6 gap-y-4">
          <div class="col-span-1">
            <div class="text-xs text-muted-foreground">原始内容</div>
            <div class="mt-1 whitespace-pre-wrap break-all text-sm">
              {{ detail.rawContent || '-' }}
            </div>
          </div>
        </div>
      </section>

      <!-- 解析与分片配置 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">解析与分片配置</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">解析器类型</div>
            <div class="mt-1 break-all text-sm">{{ parserTypeText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">分片策略</div>
            <div class="mt-1 break-all text-sm">{{ chunkStrategyText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">分片大小（{{ chunkUnit }}）</div>
            <div class="mt-1 break-all text-sm">{{ detail.chunkConfig?.chunkSize ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">分片重叠（{{ chunkUnit }}）</div>
            <div class="mt-1 break-all text-sm">{{ detail.chunkConfig?.overlap ?? '-' }}</div>
          </div>
          <template v-if="isDocling">
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">Docling 服务地址</div>
              <div class="mt-1 break-all text-sm">{{ detail.parseConfig?.doclingBaseUrl || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">Docling Token</div>
              <div class="mt-1 break-all text-sm">{{ detail.parseConfig?.doclingApiKey || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">开启 OCR</div>
              <div class="mt-1 text-sm">
                <Tag :color="detail.parseConfig?.ocr ? 'success' : 'default'">
                  {{ detail.parseConfig?.ocr ? '是' : '否' }}
                </Tag>
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">连接超时（秒）</div>
              <div class="mt-1 break-all text-sm">
                {{ detail.parseConfig?.connectTimeoutSeconds ?? '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">读取超时（秒）</div>
              <div class="mt-1 break-all text-sm">
                {{ detail.parseConfig?.readTimeoutSeconds ?? '-' }}
              </div>
            </div>
          </template>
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
    <div v-else class="py-8 text-center text-muted-foreground">未找到文档信息</div>
  </Spin>
</template>
