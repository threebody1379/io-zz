<script setup lang="ts">
import type { EmailLogDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getEmailLogDetailApi,
  getEmailLogFeatureOptions,
  getEmailLogStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | EmailLogDTO>(null);
const loading = ref(false);

const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

function statusText(code?: string) {
  if (!code) {
    return '-';
  }
  return statusOptions.value.find((item) => item.code === code)?.name ?? code;
}

function statusColor(code?: string) {
  switch (code) {
    case 'SENT':
      return 'success';
    case 'FAILED':
      return 'error';
    case 'SENDING':
      return 'processing';
    case 'PENDING':
      return 'warning';
    default:
      return 'default';
  }
}

function featureText(code?: string) {
  if (!code) {
    return '';
  }
  return featureOptions.value.find((item) => item.code === code)?.name ?? code;
}

const paramsText = computed(() => {
  const params = detailData.value?.params;
  if (!params || !Object.keys(params).length) {
    return '';
  }
  try {
    return JSON.stringify(params, null, 2);
  } catch {
    return String(params);
  }
});

function ruleText() {
  const log = detailData.value;
  if (!log) {
    return '-';
  }
  const name = log.rule?.name;
  if (log.ruleCode) {
    return name && name !== log.ruleCode
      ? `${name}（${log.ruleCode}）`
      : log.ruleCode;
  }
  return name ?? '-';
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
      detailData.value = await getEmailLogDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('日志详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getEmailLogStatusOptions().then((options) => {
  statusOptions.value = options;
});
getEmailLogFeatureOptions().then((options) => {
  featureOptions.value = options;
});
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
            <div class="text-xs text-muted-foreground">日志 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.id }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发送状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizType || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizNo || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">关联规则</div>
            <div class="mt-1 break-all text-sm">{{ ruleText() }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">发送特性</div>
            <div class="mt-1 space-x-1">
              <template v-for="f in detailData.features ?? []" :key="f">
                <Tag color="blue">{{ featureText(f) }}</Tag>
              </template>
              <span v-if="!(detailData.features ?? []).length">-</span>
            </div>
          </div>
        </div>
      </section>

      <!-- 邮件信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">邮件信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">主题</div>
            <div class="mt-1 break-all text-sm">{{ detailData.subject || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">收件人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.recipients || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">抄送人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.ccMails || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">邮件正文</div>
            <div class="mt-1 whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">
              {{ detailData.content || '-' }}
            </div>
          </div>
        </div>
      </section>

      <!-- 业务参数 -->
      <template v-if="paramsText">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">业务参数</span>
          </div>
          <pre class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">{{ paramsText }}</pre>
        </section>
      </template>

      <!-- 附件 -->
      <template v-if="(detailData.attachments ?? []).length">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">附件（{{ detailData.attachments?.length }}）</span>
          </div>
          <ul class="space-y-1">
            <li
              v-for="(attachment, index) in detailData.attachments ?? []"
              :key="`${attachment.fileName ?? 'file'}-${index}`"
              class="break-all text-sm"
            >
              {{ index + 1 }}. {{ attachment.fileName || '-' }}
            </li>
          </ul>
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
