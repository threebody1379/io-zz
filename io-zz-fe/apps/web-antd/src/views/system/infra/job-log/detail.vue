<script setup lang="ts">
import type { JobLogDTO, JobRunStatus } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getJobLogDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | JobLogDTO>(null);
const loading = ref(false);

/** 执行状态 Tag 颜色 */
function statusColor(status?: JobRunStatus) {
  switch (status) {
    case 'SUCCESS':
      return 'success';
    case 'FAIL':
      return 'error';
    default:
      return 'default';
  }
}

/** 执行状态中文文案 */
function statusText(status?: JobRunStatus) {
  const map: Record<string, string> = {
    SUCCESS: '成功',
    FAIL: '失败',
  };
  return status ? (map[status] ?? status) : '-';
}

/** 上下文/结果 JSON 格式化（非对象时转为单行字符串） */
function prettyJson(obj?: Record<string, unknown>) {
  if (!obj) {
    return '';
  }
  try {
    return JSON.stringify(obj, null, 2);
  } catch {
    return String(obj);
  }
}

/** 是否展示 JSON 块：仅当有内容时 */
const hasContext = computed(() => !!detailData.value?.context);
const hasResult = computed(() => !!detailData.value?.result);

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getJobLogDetailApi(id);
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
            <div class="text-xs text-muted-foreground">任务名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源服务</div>
            <div class="mt-1 break-all text-sm">{{ detailData.serverName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">执行状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">链路 ID（traceId）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.traceId || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">开始时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.startTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">结束时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.endTime) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">处理类（handler）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.handler || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 运行上下文 / 结果 -->
      <template v-if="hasContext || hasResult || detailData.errorMsg">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">运行输出</span>
          </div>
          <div v-if="hasContext" class="col-span-2">
            <div class="mb-1 text-xs text-muted-foreground">运行上下文（context）</div>
            <pre
              class="max-h-96 overflow-auto whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs"
              >{{ prettyJson(detailData.context) }}</pre>
          </div>
          <div v-if="hasResult" class="mt-4 col-span-2">
            <div class="mb-1 text-xs text-muted-foreground">运行结果（result）</div>
            <pre
              class="max-h-96 overflow-auto whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs"
              >{{ prettyJson(detailData.result) }}</pre>
          </div>
          <div v-if="detailData.errorMsg" class="mt-4 col-span-2">
            <div class="mb-1 text-xs text-muted-foreground">失败/异常信息（errorMsg）</div>
            <pre
              class="max-h-96 overflow-auto whitespace-pre-wrap break-all rounded-md bg-red-50 p-3 font-mono text-xs"
              >{{ detailData.errorMsg }}</pre>
          </div>
        </section>
      </template>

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
