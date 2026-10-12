<script setup lang="ts">
import type { KnowledgeDataSourceDTO, KnowledgeDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getCredentialListApi, getKnowledgeDataSourceListApi, getKnowledgeDetailApi, getKnowledgeStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 知识库 ID */
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
/** 数据源 ID → 名称 */
const dataSourceMap = ref<Map<number, string>>(new Map());
/** 凭证 code → 名称 */
const credentialMap = ref<Map<string, string>>(new Map());
/** 模型 code → 名称 */
const modelMap = ref<Map<string, string>>(new Map());
const detail = ref<null | KnowledgeDTO>(null);
const loading = ref(false);

const statusText = computed(() => {
  const status = detail.value?.status;
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
});

function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : 'default';
}

/** 数据源名称反查 */
function dataSourceName(id?: number) {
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
      detail.value = await getKnowledgeDetailApi(id);
    } catch {
      detail.value = null;
      message.error('知识库详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getKnowledgeStatusOptions().then((options) => {
  statusOptions.value = options;
});

getKnowledgeDataSourceListApi().then((list) => {
  dataSourceMap.value = new Map<number, string>(
    list.map((item: KnowledgeDataSourceDTO) => [item.id, item.name ?? '']),
  );
});

getCredentialListApi({ needModels: true }).then((list) => {
  const cMap = new Map<string, string>();
  const mMap = new Map<string, string>();
  for (const item of list) {
    if (item.code) {
      cMap.set(item.code, item.name ?? item.code);
    }
    for (const m of item.models ?? []) {
      if (m.code) {
        mMap.set(m.code, m.name ?? m.code);
      }
    }
  }
  credentialMap.value = cMap;
  modelMap.value = mMap;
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
            <div class="text-xs text-muted-foreground">知识库名称</div>
            <div class="mt-1 break-all text-sm">{{ detail.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">知识库编码</div>
            <div class="mt-1 break-all text-sm">{{ detail.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">数据源</div>
            <div class="mt-1 break-all text-sm">{{ dataSourceName(detail.knowledgeDataSourceId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detail.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div class="col-span-2">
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

      <!-- 关联信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">关联信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">嵌入模型凭证</div>
            <div class="mt-1 break-all text-sm">
              {{
                detail.credentialCode
                  ? (credentialMap.get(detail.credentialCode) ?? detail.credentialCode)
                  : '-'
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">向量模型</div>
            <div class="mt-1 break-all text-sm">
              {{ detail.modelCode ? (modelMap.get(detail.modelCode) ?? detail.modelCode) : '（默认）' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">知识集合</div>
            <div v-if="detail.collections?.length" class="mt-1 flex flex-col gap-1">
              <span
                v-for="item in detail.collections"
                :key="item.id"
                class="text-sm"
              >
                {{ item.name || `（${item.id}）` }}
              </span>
            </div>
            <div v-else class="mt-1 text-sm">-</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">文档</div>
            <div v-if="detail.documents?.length" class="mt-1 flex flex-col gap-1">
              <span
                v-for="item in detail.documents"
                :key="item.id"
                class="text-sm"
              >
                {{ item.title || `（${item.id}）` }}
              </span>
            </div>
            <div v-else class="mt-1 text-sm">-</div>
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
    <div v-else class="py-8 text-center text-muted-foreground">未找到知识库信息</div>
  </Spin>
</template>
