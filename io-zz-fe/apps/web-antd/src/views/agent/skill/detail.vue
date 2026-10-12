<script setup lang="ts">
import type { SkillDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, message, Spin, Tag } from 'ant-design-vue';

import {
  downloadSkillApi,
  getSkillDetailApi,
  getSkillToolTypeOptions,
  getSkillWebOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 技能 ID */
  id?: number;
}>();

const statusOptions = ref<WebOption[]>([]);
const toolTypeOptions = ref<WebOption[]>([]);
const detail = ref<null | SkillDTO>(null);
const loading = ref(false);
const downloading = ref(false);

const statusText = computed(() => {
  const status = detail.value?.status;
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
});

function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : 'default';
}

/** 工具来源文案（INNER / MCP） */
function toolTypeText(type?: string) {
  return toolTypeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

/** 工具状态文案（ENABLE / DISABLE） */
function toolStatusText(status?: string) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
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
      detail.value = await getSkillDetailApi(id, true);
    } catch {
      detail.value = null;
      message.error('技能详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSkillWebOptions().then((options) => {
  statusOptions.value = options;
});

getSkillToolTypeOptions().then((options) => {
  toolTypeOptions.value = options;
});

async function handleDownload() {
  if (!detail.value?.uri) {
    message.warning('该技能尚未关联资源包，无法下载');
    return;
  }
  downloading.value = true;
  try {
    await downloadSkillApi(detail.value.id);
  } catch {
    message.error('下载失败');
  } finally {
    downloading.value = false;
  }
}
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detail">
      <div class="mb-3 flex items-center justify-end">
        <Button
          :disabled="!detail.uri"
          :loading="downloading"
          type="primary"
          @click="handleDownload"
        >
          下载资源包
        </Button>
      </div>

      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">技能 ID</div>
            <div class="mt-1 break-all text-sm">{{ detail.id }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">技能编码</div>
            <div class="mt-1 break-all text-sm">{{ detail.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">技能名称</div>
            <div class="mt-1 break-all text-sm">{{ detail.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detail.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">文件名</div>
            <div class="mt-1 break-all text-sm">{{ detail.filename || '（暂无）' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">技能描述</div>
            <div class="mt-1 whitespace-pre-wrap break-all text-sm">
              {{ detail.description || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">上下文参数</div>
            <div v-if="detail.context?.length" class="mt-1 flex flex-col gap-1">
              <div
                v-for="(item, index) in detail.context"
                :key="index"
                class="flex flex-wrap items-center gap-2 text-sm"
              >
                <span class="font-medium">{{ item.key || '-' }}</span>
                <Tag :color="item.required ? 'warning' : 'default'">
                  {{ item.required ? '必填' : '选填' }}
                </Tag>
                <span class="break-all text-muted-foreground">{{ item.value || '-' }}</span>
                <span v-if="item.description" class="break-all text-muted-foreground">
                  （{{ item.description }}）
                </span>
              </div>
            </div>
            <div v-else class="mt-1 text-sm">-</div>
          </div>
        </div>
      </section>

      <!-- 关联工具 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">关联工具</span>
        </div>
        <div v-if="detail.tools?.length" class="flex flex-col gap-2">
          <div
            v-for="(item, index) in detail.tools"
            :key="item.id ?? index"
            class="flex flex-wrap items-center gap-2 text-sm"
          >
            <Tag :color="item.type === 'MCP' ? 'processing' : 'default'">
              {{ toolTypeText(item.type) }}
            </Tag>
            <span class="break-all font-medium">{{ item.toolName || '-' }}</span>
            <span class="text-xs text-muted-foreground">
              优先级 {{ item.priority ?? '-' }}
            </span>
            <Tag :color="item.status === 'ENABLE' ? 'success' : 'default'">
              {{ toolStatusText(item.status) }}
            </Tag>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">未绑定工具</div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 系统信息 -->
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
    <div v-else class="py-8 text-center text-muted-foreground">未找到技能信息</div>
  </Spin>
</template>
