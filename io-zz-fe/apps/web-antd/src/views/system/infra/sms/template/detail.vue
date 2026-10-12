<script setup lang="ts">
import type {
  SmsProviderMeta,
  SmsTemplateDTO,
  SmsTemplateStatus,
  SmsTemplateType,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  formatRateLimitRule,
  getSmsTemplateDetailApi,
  getSmsTemplateStatusOptions,
  getSmsTemplateTypeOptions,
  rateLimitTimeUnitText,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SmsTemplateDTO>(null);
const loading = ref(false);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function typeText(type?: SmsTemplateType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: SmsTemplateStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: SmsTemplateStatus) {
  switch (status) {
    case 'DISABLED':
      return 'default';
    case 'ENABLED':
      return 'success';
    case 'PENDING':
      return 'warning';
    default:
      return 'default';
  }
}

/** 供应商绑定展示（providerMap 有名称时优先展示名称） */
function providerRows(): { code: string; msgCode?: string; name?: string; priority?: number }[] {
  const template = detailData.value;
  if (!template) {
    return [];
  }
  return (template.providers ?? []).map((meta: SmsProviderMeta) => ({
    ...meta,
    name: template.providerMap?.[meta.code ?? '']?.name ?? meta.name ?? meta.code ?? '',
  }));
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
      detailData.value = await getSmsTemplateDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('模板详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSmsTemplateTypeOptions().then((options) => {
  typeOptions.value = options;
});
getSmsTemplateStatusOptions().then((options) => {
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
            <div class="text-xs text-muted-foreground">模板名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">模板编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1 text-sm">
              <Tag color="blue">{{ typeText(detailData.type) }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最大重试次数</div>
            <div class="mt-1 text-sm">{{ detailData.maxRetryCount ?? '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">模板内容</div>
            <div class="mt-1 whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">
              {{ detailData.content || '-' }}
            </div>
          </div>
        </div>
      </section>

      <!-- 关联供应商 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">关联供应商（{{ providerRows().length }}）</span>
        </div>
        <div v-if="providerRows().length">
          <div class="mb-2 grid grid-cols-[1fr_1.2fr_1.2fr_0.8fr] gap-2 text-xs text-muted-foreground">
            <span>供应商编码</span>
            <span>供应商名称</span>
            <span>供应商侧模板编码</span>
            <span>优先级</span>
          </div>
          <div
            v-for="meta in providerRows()"
            :key="meta.code"
            class="grid grid-cols-[1fr_1.2fr_1.2fr_0.8fr] gap-2 text-sm"
          >
            <span class="break-all">{{ meta.code || '-' }}</span>
            <span class="break-all">{{ meta.name || '-' }}</span>
            <span class="break-all">{{ meta.msgCode || '-' }}</span>
            <span>{{ meta.priority ?? '-' }}</span>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">暂未绑定供应商</div>
      </section>

      <!-- 限流规则 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">限流规则</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">限制说明</div>
            <div class="mt-1 break-all text-sm">
              {{ formatRateLimitRule(detailData.limitRule) || '不限制' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">允许次数</div>
            <div class="mt-1 text-sm">{{ detailData.limitRule?.permit ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">间隔数值</div>
            <div class="mt-1 text-sm">{{ detailData.limitRule?.interval ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">间隔单位</div>
            <div class="mt-1 text-sm">
              {{ rateLimitTimeUnitText(detailData.limitRule?.timeUnit) || '-' }}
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
