<script setup lang="ts">
import type { EnableStatus, ToolDTO, ToolJsonSchema, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { formatToolSchema, getToolDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const typeOptions = ref<WebOption[]>([{ code: 'HTTP', name: 'HTTP 调用' }]);
const detailData = ref<null | ToolDTO>(null);
const loading = ref(false);

const typeText = computed(() => {
  const type = detailData.value?.type;
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
});

const statusText = computed(() => {
  const status = detailData.value?.status;
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
});

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function configText(config?: null | Record<string, unknown>): string {
  if (!config) return '-';
  try {
    return JSON.stringify(config, null, 2);
  } catch {
    return String(config);
  }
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
      detailData.value = await getToolDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('工具详情加载失败');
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
      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">工具名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1 break-all text-sm">{{ typeText }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">描述</div>
            <div class="mt-1 break-all text-sm">{{ detailData.description || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">{{ statusText }}</Tag>
            </div>
          </div>
        </div>
      </section>

      <!-- 类型配置 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">类型配置 (config)</span>
        </div>
        <pre
          class="max-h-72 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
          >{{ configText(detailData.config) }}</pre>
      </section>

      <!-- 入参 Schema -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">入参 Schema</span>
        </div>
        <pre
          class="max-h-72 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ formatToolSchema(detailData.inputSchema as null | ToolJsonSchema) }}</pre>
      </section>

      <!-- 出参 Schema -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">出参 Schema</span>
        </div>
        <pre
          class="max-h-72 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ formatToolSchema(detailData.outputSchema as null | ToolJsonSchema) }}</pre>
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
