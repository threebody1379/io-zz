<script setup lang="ts">
import type { AnnounceDTO } from '#/api';

import { ref, watch } from 'vue';

import { Modal, Spin, message } from 'ant-design-vue';

import { getAnnounceDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 公告 ID */
  id?: number;
  open: boolean;
}>();

const emit = defineEmits<{ 'update:open': [boolean] }>();

const loading = ref(false);
const detailData = ref<AnnounceDTO | null>(null);

/** 打开时按 id 拉完整详情（列表 content 可能被截断） */
async function loadDetail() {
  if (props.id === undefined) {
    return;
  }
  loading.value = true;
  try {
    detailData.value = await getAnnounceDetailApi(props.id);
  } catch {
    detailData.value = null;
    message.error('公告详情加载失败');
  } finally {
    loading.value = false;
  }
}

watch(
  () => [props.open, props.id],
  ([open]) => {
    if (open) {
      detailData.value = null;
      loadDetail();
    }
  },
  { immediate: true },
);
</script>

<template>
  <Modal
    :open="open"
    :footer="null"
    :title="detailData?.title || '公告详情'"
    width="720px"
    @update:open="(v: boolean) => emit('update:open', v)"
  >
    <Spin :spinning="loading">
      <div v-if="detailData">
        <div
          class="mb-3 flex flex-wrap gap-x-6 gap-y-1 text-xs text-muted-foreground"
        >
          <span>发布时间：{{ formatDateTime(detailData.publishTime) }}</span>
          <span v-if="detailData.bizType">
            业务类型：{{ detailData.bizType }}
          </span>
          <span>优先级：{{ detailData.priority ?? 0 }}</span>
        </div>
        <div
          class="whitespace-pre-wrap break-all rounded-md bg-muted/40 p-3 text-sm leading-relaxed"
        >
          {{ detailData.content || '-' }}
        </div>
      </div>
    </Spin>
  </Modal>
</template>
