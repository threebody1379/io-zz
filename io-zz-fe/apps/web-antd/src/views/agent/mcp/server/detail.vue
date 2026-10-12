<script setup lang="ts">
import type { EnableStatus, McpServerDTO, McpServerHealth, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMcpServerDetailApi,
  getMcpServerHealthOptions,
  getMcpServerTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const typeOptions = ref<WebOption[]>([]);
const healthOptions = ref<WebOption[]>([]);
const detailData = ref<null | McpServerDTO>(null);
const loading = ref(false);

const typeText = computed(() => {
  const type = detailData.value?.type;
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
});

const healthText = computed(() => {
  const status = detailData.value?.healthStatus;
  return healthOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
});

const statusText = computed(() => {
  const status = detailData.value?.status;
  return status === 'ENABLE' ? '启用' : status === 'DISABLE' ? '禁用' : '-';
});

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function healthColor(status?: McpServerHealth) {
  return status === 'ONLINE' ? 'success' : status === 'OFFLINE' ? 'error' : 'default';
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
      detailData.value = await getMcpServerDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('MCP Server 详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMcpServerTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMcpServerHealthOptions().then((options) => {
  healthOptions.value = options;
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
            <div class="text-xs text-muted-foreground">服务器名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">服务器编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">连接类型</div>
            <div class="mt-1 break-all text-sm">{{ typeText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">远程地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.url || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">端点路径</div>
            <div class="mt-1 break-all text-sm">{{ detailData.endpoint || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">启动命令</div>
            <div class="mt-1 break-all text-sm">{{ detailData.command || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">命令参数</div>
            <div class="mt-1 break-all text-sm">{{ detailData.args || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">简短描述</div>
            <div class="mt-1 break-all text-sm">{{ detailData.shortDesc || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 健康信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">健康信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">健康状态</div>
            <div class="mt-1">
              <Tag :color="healthColor(detailData.healthStatus)">{{ healthText }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最近健康检查时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.lastHealthCheckTime) }}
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
