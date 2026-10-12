<script setup lang="ts">
import type { SmsProviderDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin } from 'ant-design-vue';

import { getSmsProviderDetailApi, getSmsProviderTypeOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const typeOptions = ref<WebOption[]>([]);
const detailData = ref<null | SmsProviderDTO>(null);
const loading = ref(false);

const typeText = computed(() => {
  const type = detailData.value?.type;
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
});

/** 敏感凭据脱敏展示：仅保留前 4 后 4 位 */
function maskSecret(value?: string) {
  if (!value) {
    return '-';
  }
  return value.length <= 8 ? '****' : `${value.slice(0, 4)}****${value.slice(-4)}`;
}

/** 已知字段之外的其它配置项（作为扩展展示） */
const KNOWN_CONFIG_KEYS = new Set(['accessKeyId', 'accessKeySecret', 'endpoint', 'failRate']);
const extraConfig = computed<[string, unknown][]>(() => {
  const config = detailData.value?.config ?? {};
  return Object.entries(config).filter(([key]) => !KNOWN_CONFIG_KEYS.has(key));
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
      detailData.value = await getSmsProviderDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSmsProviderTypeOptions().then((options) => {
  typeOptions.value = options;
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
            <div class="text-xs text-muted-foreground">配置名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">供应商编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1 break-all text-sm">{{ typeText }}</div>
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
        <template v-if="detailData.type === 'MOCK'">
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">模拟失败率</div>
              <div class="mt-1 text-sm">
                {{ detailData.config?.failRate != null ? `${detailData.config?.failRate}%` : '始终成功' }}
              </div>
            </div>
          </div>
        </template>
        <template v-else-if="detailData.type === 'ALIYUN'">
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">AccessKey ID</div>
              <div class="mt-1 break-all text-sm">
                {{ (detailData.config?.accessKeyId as string | undefined) || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">AccessKey Secret</div>
              <div class="mt-1 break-all text-sm">
                {{ maskSecret(detailData.config?.accessKeySecret as string | undefined) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">服务接入点</div>
              <div class="mt-1 break-all text-sm">
                {{ (detailData.config?.endpoint as string | undefined) || '默认 dysmsapi.aliyuncs.com' }}
              </div>
            </div>
          </div>
        </template>
        <div v-if="extraConfig.length" class="mt-4">
          <div class="mb-1 text-xs text-muted-foreground">其他配置</div>
          <div class="space-y-1">
            <div v-for="[key, value] in extraConfig" :key="key" class="text-sm">
              <span class="text-muted-foreground">{{ key }}</span> =
              <span class="break-all">{{ typeof value === 'object' ? JSON.stringify(value) : String(value) }}</span>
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
