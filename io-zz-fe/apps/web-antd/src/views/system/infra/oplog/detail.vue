<script setup lang="ts">
import type { OplogDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin } from 'ant-design-vue';

import { getOplogDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | OplogDTO>(null);
const loading = ref(false);

/** 耗时展示文本 */
function timeCostText(cost?: number) {
  return cost === undefined || cost === null ? '-' : `${cost} ms`;
}

/** 请求/响应内容美化：可解析 JSON 时格式化缩进，否则按原文展示 */
function prettyText(raw?: string) {
  if (!raw) {
    return '';
  }
  const trimmed = raw.trim();
  if (!trimmed) {
    return '';
  }
  try {
    return JSON.stringify(JSON.parse(trimmed), null, 2);
  } catch {
    return trimmed;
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
      detailData.value = await getOplogDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('日志详情加载失败');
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
      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">操作名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源服务</div>
            <div class="mt-1 break-all text-sm">{{ detailData.serverName || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">链路 ID（traceId）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.traceId || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">客户端 IP</div>
            <div class="mt-1 break-all text-sm">{{ detailData.ip || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">耗时</div>
            <div class="mt-1 break-all text-sm">{{ timeCostText(detailData.timeCost) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">操作时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.opTime) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">请求路径</div>
            <div class="mt-1 break-all text-sm">{{ detailData.url || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">处理类（handler）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.handler || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 请求 / 响应内容 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">调用内容</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="mb-1 text-xs text-muted-foreground">请求内容（req）</div>
            <pre
              v-if="prettyText(detailData.req)"
              class="max-h-96 overflow-auto whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs"
              >{{ prettyText(detailData.req) }}</pre>
            <div v-else class="text-sm">-</div>
          </div>
          <div class="col-span-2">
            <div class="mb-1 text-xs text-muted-foreground">响应内容（resp）</div>
            <pre
              v-if="prettyText(detailData.resp)"
              class="max-h-96 overflow-auto whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs"
              >{{ prettyText(detailData.resp) }}</pre>
            <div v-else class="text-sm">-</div>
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
        </div>
      </section>
    </div>
  </Spin>
</template>
