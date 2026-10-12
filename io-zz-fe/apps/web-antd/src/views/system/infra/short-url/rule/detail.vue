<script setup lang="ts">
import type { ShortUrlRuleDTO, ShortUrlRuleStatus } from '#/api';

import { computed, ref, watch } from 'vue';

import { Tag, message, Spin } from 'ant-design-vue';

import { getShortUrlRuleDetailApi, getShortUrlRuleStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const statusOptions = ref<{ code: string; name: string }[]>([]);
const detailData = ref<null | ShortUrlRuleDTO>(null);
const loading = ref(false);

function statusText(status?: ShortUrlRuleStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: ShortUrlRuleStatus) {
  switch (status) {
    case 'ENABLE':
      return 'success';
    case 'DISABLE':
      return 'default';
    default:
      return 'default';
  }
}

/** 过期时长中文展示（秒 → 天/时/分/秒） */
const expireText = computed(() => {
  const sec = detailData.value?.expireSec;
  if (sec === undefined || sec === null || sec <= 0) {
    return '长期有效';
  }
  const days = Math.floor(sec / 86400);
  const hours = Math.floor((sec % 86400) / 3600);
  const minutes = Math.floor((sec % 3600) / 60);
  if (days > 0) {
    return `${days} 天`;
  }
  if (hours > 0) {
    return `${hours} 小时`;
  }
  if (minutes > 0) {
    return `${minutes} 分钟`;
  }
  return `${sec} 秒`;
});

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getShortUrlRuleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getShortUrlRuleStatusOptions().then((options) => {
  statusOptions.value = options;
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
            <div class="text-xs text-muted-foreground">规则名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">规则编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
        </div>
      </section>

      <!-- 配置信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">配置信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">原始主机域名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.originalHost || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">短码主机域名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.shortCodeHost || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">过期时长</div>
            <div class="mt-1 text-sm">{{ expireText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最大访问次数</div>
            <div class="mt-1 text-sm">
              {{ detailData.maxAccessLimit === undefined || detailData.maxAccessLimit === null || detailData.maxAccessLimit <= 0 ? '不限制' : detailData.maxAccessLimit }}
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
