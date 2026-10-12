<script setup lang="ts">
import type { SmsMsgDTO, SmsMsgStatus, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getSmsMsgDetailApi, getSmsMsgStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SmsMsgDTO>(null);
const loading = ref(false);

const statusOptions = ref<WebOption[]>([]);

function statusText(status?: SmsMsgStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: SmsMsgStatus) {
  switch (status) {
    case 'RECEIVED':
      return 'success';
    case 'FAILED':
      return 'error';
    case 'UNRECEIVED':
      return 'warning';
    case 'DELIVERED':
      return 'blue';
    case 'PROCESSING':
      return 'processing';
    default:
      return 'default';
  }
}

function templateText() {
  const msg = detailData.value;
  if (!msg) {
    return '-';
  }
  const name = msg.template?.name;
  if (msg.templateCode) {
    return name && name !== msg.templateCode
      ? `${name}（${msg.templateCode}）`
      : msg.templateCode;
  }
  return name ?? '-';
}

const paramsText = computed(() => {
  const params = detailData.value?.contentParams;
  if (!params || !Object.keys(params).length) {
    return '';
  }
  try {
    return JSON.stringify(params, null, 2);
  } catch {
    return String(params);
  }
});

const providerMetaText = computed(() => {
  const meta = detailData.value?.providerMeta;
  if (!meta) {
    return '';
  }
  try {
    return JSON.stringify(meta, null, 2);
  } catch {
    return String(meta);
  }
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
      detailData.value = await getSmsMsgDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('短信记录详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSmsMsgStatusOptions().then((options) => {
  statusOptions.value = options;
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
            <div class="text-xs text-muted-foreground">消息 ID</div>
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
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">关联模板</div>
            <div class="mt-1 break-all text-sm">{{ templateText() }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">接收手机号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.mobile || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">批量批次 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.batchId ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizType || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizNo || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发送时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.sendTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">回执时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.reportTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">失败重试次数</div>
            <div class="mt-1 text-sm">{{ detailData.failCount ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">供应商消息 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.providerMsgId || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 短信内容 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">短信内容</span>
        </div>
        <div class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">
          {{ detailData.content || '-' }}
        </div>
      </section>

      <!-- 渲染参数 -->
      <template v-if="paramsText">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">渲染参数</span>
          </div>
          <pre class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">{{
            paramsText
          }}</pre>
        </section>
      </template>

      <!-- 供应商快照 -->
      <template v-if="providerMetaText">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">供应商快照</span>
          </div>
          <pre class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">{{
            providerMetaText
          }}</pre>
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
