<script setup lang="ts">
import type { EmailRuleDTO, EmailRuleStatus, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { Tag, message, Spin } from 'ant-design-vue';

import {
  formatRateLimitRule,
  getEmailProviderListApi,
  getEmailRuleDetailApi,
  getEmailRuleStatusOptions,
  rateLimitTimeUnitText,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const providerOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const detailData = ref<null | EmailRuleDTO>(null);
const loading = ref(false);

function statusText(status?: EmailRuleStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: EmailRuleStatus) {
  switch (status) {
    case 'ENABLED':
      return 'success';
    case 'PENDING':
      return 'warning';
    case 'DISABLED':
      return 'default';
    default:
      return 'default';
  }
}

const providerMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of providerOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

const providerText = computed(() => {
  const code = detailData.value?.providerCode;
  if (!code) {
    return '-';
  }
  return detailData.value?.provider?.name ?? providerMap.value[code] ?? code;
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
      detailData.value = await getEmailRuleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getEmailProviderListApi().then((list) => {
  providerOptions.value = list.map((item) => ({
    code: item.code ?? '',
    name: item.name ?? item.code ?? '',
  }));
});
getEmailRuleStatusOptions().then((options) => {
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
            <div class="text-xs text-muted-foreground">邮件供应商</div>
            <div class="mt-1 break-all text-sm">{{ providerText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优先级</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? 100 }}</div>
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

      <!-- 规则信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">规则信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">内容构建器</div>
            <div class="mt-1 break-all text-sm">{{ detailData.contentBuilder || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">默认主题</div>
            <div class="mt-1 break-all text-sm">{{ detailData.defaultSubject || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">默认收件人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.defaultRecipients || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">模板内容</div>
            <div class="mt-1 break-all whitespace-pre-wrap text-sm">
              {{ detailData.templateContent || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">特性</div>
            <div class="mt-1 space-x-1">
              <template v-for="f in detailData.features ?? []" :key="f">
                <Tag color="blue">{{ f }}</Tag>
              </template>
              <span v-if="!(detailData.features ?? []).length">-</span>
            </div>
          </div>
        </div>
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
