<script setup lang="ts">
import type { EmailProviderDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getEmailProviderBeanOptions, getEmailProviderDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const beanOptions = ref<WebOption[]>([]);
const detailData = ref<EmailProviderDTO | null>(null);
const loading = ref(false);

const config = computed<Record<string, unknown>>(
  () => detailData.value?.config ?? {},
);
const beanText = computed(() => {
  const bean = detailData.value?.bean;
  return beanOptions.value.find((item) => item.code === bean)?.name ?? bean ?? '-';
});
const properties = computed<[string, string][]>(() => {
  const p = config.value.properties as Record<string, string> | undefined;
  return p ? Object.entries(p) : [];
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
      detailData.value = await getEmailProviderDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getEmailProviderBeanOptions().then((options) => {
  beanOptions.value = options;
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
            <div class="text-xs text-muted-foreground">发送方式</div>
            <div class="mt-1 break-all text-sm">{{ beanText }}</div>
          </div>
        </div>
      </section>

      <!-- 配置信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">配置信息（SMTP）</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">SMTP 主机</div>
            <div class="mt-1 break-all text-sm">{{ (config.host as string) || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">端口</div>
            <div class="mt-1 text-sm">{{ (config.port as number) ?? 25 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ (config.username as string) || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发件人显示名</div>
            <div class="mt-1 break-all text-sm">{{ (config.displayName as string) || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">密码</div>
            <div class="mt-1 text-sm">
              <Tag color="warning">••••••••</Tag>
            </div>
          </div>
        </div>
        <div v-if="properties.length" class="mt-4">
          <div class="mb-1 text-xs text-muted-foreground">额外 JavaMail 属性</div>
          <div class="space-y-1">
            <div v-for="[k, v] in properties" :key="k" class="text-sm">
              <span class="text-muted-foreground">{{ k }}</span> = <span>{{ v }}</span>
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
