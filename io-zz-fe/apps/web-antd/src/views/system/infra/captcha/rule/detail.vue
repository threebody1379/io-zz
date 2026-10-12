<script setup lang="ts">
import type { CaptchaRuleDTO, CaptchaRuleStatus, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  formatRateLimitRule,
  getCaptchaRuleDetailApi,
  getCaptchaRuleStatusOptions,
  getCaptchaRuleTypeOptions,
  rateLimitTimeUnitText,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | CaptchaRuleDTO>(null);
const loading = ref(false);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function typeText(code?: string) {
  if (!code) {
    return '-';
  }
  return typeOptions.value.find((item) => item.code === code)?.name ?? code;
}

function statusText(status?: CaptchaRuleStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: CaptchaRuleStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

/** 有效时长展示：优先折算为分钟 / 小时，否则展示秒 */
function expireText(seconds?: number) {
  if (seconds === undefined || seconds === null) {
    return '-';
  }
  if (seconds % 3600 === 0) {
    return `${seconds / 3600} 小时`;
  }
  if (seconds % 60 === 0) {
    return `${seconds / 60} 分钟`;
  }
  return `${seconds} 秒`;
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
      detailData.value = await getCaptchaRuleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCaptchaRuleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getCaptchaRuleStatusOptions().then((options) => {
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
            <div class="text-xs text-muted-foreground">规则 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.id }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">规则编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发送类型</div>
            <div class="mt-1 text-sm">
              <Tag :color="detailData.type === 'SMS' ? 'blue' : 'purple'">
                {{ typeText(detailData.type) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">模板编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.templateCode || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">验证码位数</div>
            <div class="mt-1 break-all text-sm">{{ detailData.digit ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">有效时长</div>
            <div class="mt-1 break-all text-sm">{{ expireText(detailData.expireSeconds) }}</div>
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
