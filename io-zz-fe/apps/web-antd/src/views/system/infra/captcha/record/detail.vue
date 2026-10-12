<script setup lang="ts">
import type { CaptchaDTO, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getCaptchaDetailApi, getCaptchaStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | CaptchaDTO>(null);
const loading = ref(false);

const statusOptions = ref<WebOption[]>([]);

const STATUS_COLOR: Record<string, string> = {
  PENDING: 'processing',
  USED: 'success',
  EXPIRED: 'default',
};

function statusText(code?: string) {
  if (!code) {
    return '-';
  }
  return statusOptions.value.find((item) => item.code === code)?.name ?? code;
}

function statusColor(code?: string) {
  return STATUS_COLOR[code ?? ''] ?? 'default';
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
      detailData.value = await getCaptchaDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('验证码记录加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCaptchaStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 验证码信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">验证码信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">记录 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.id }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">验证码内容</div>
            <div class="mt-1 break-all font-mono text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">接收方（手机号 / 邮箱）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.recipient || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">过期时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.expireTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联规则</div>
            <div class="mt-1 break-all text-sm">{{ detailData.ruleCode || '-' }}</div>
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
