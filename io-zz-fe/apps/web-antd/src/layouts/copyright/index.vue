<script setup lang="ts">
import type { AppCopyrightConfig } from '#/api';

import { computed, ref, watch } from 'vue';

import { Empty, Modal, Spin } from 'ant-design-vue';

import { getCopyrightConfig } from '#/api';

const props = defineProps<{
  /** 是否打开弹窗 */
  open: boolean;
}>();

const emit = defineEmits<{ 'update:open': [boolean] }>();

interface CopyrightItem {
  /** 展示名 */
  label: string;
  /** 外链（仅 ICP 备案有） */
  link?: string;
  /** 取值 */
  value: string;
}

const loading = ref(false);
const config = ref<AppCopyrightConfig | null>(null);

/** 展示项：未配置（空值）的项不展示 */
const items = computed<CopyrightItem[]>(() => {
  const data = config.value;
  if (!data) {
    return [];
  }
  return [
    { label: '公司名称', value: data.companyName },
    { label: '联系人', value: data.contactName },
    { label: '联系电话', value: data.contactPhone },
    { label: '联系地址', value: data.contactAddress },
    { label: '版权声明', value: data.copyright },
    { label: 'ICP备案', link: data.icpLink, value: data.icp },
  ].filter((item) => item.value);
});

/** 打开时加载版权配置（应用配置字典，已全局缓存） */
async function loadConfig() {
  loading.value = true;
  try {
    config.value = await getCopyrightConfig();
  } catch {
    config.value = null;
  } finally {
    loading.value = false;
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      loadConfig();
    }
  },
  { immediate: true },
);
</script>

<template>
  <Modal
    :footer="null"
    :open="open"
    title="版权信息"
    width="520px"
    @update:open="(v: boolean) => emit('update:open', v)"
  >
    <Spin :spinning="loading">
      <div v-if="items.length" class="divide-y divide-border py-1 text-sm">
        <div
          v-for="item in items"
          :key="item.label"
          class="flex items-start gap-x-3 py-2.5"
        >
          <span class="w-20 shrink-0 text-muted-foreground">
            {{ item.label }}
          </span>
          <a
            v-if="item.link"
            :href="item.link"
            class="min-w-0 flex-1 break-all hover:underline"
            target="_blank"
            rel="noreferrer"
          >
            {{ item.value }}
          </a>
          <span v-else class="min-w-0 flex-1 break-all">{{ item.value }}</span>
        </div>
      </div>
      <Empty v-else-if="!loading" description="暂无版权信息" />
    </Spin>
  </Modal>
</template>
