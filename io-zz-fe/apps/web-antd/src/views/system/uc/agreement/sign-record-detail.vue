<script setup lang="ts">
import type { AgreementSignRecordDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin } from 'ant-design-vue';

import {
  getAgreementDetailApi,
  getAgreementSignRecordDetailApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<AgreementSignRecordDTO | null>(null);
const loading = ref(false);
const agreementName = ref('-');

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      agreementName.value = '-';
      return;
    }
    loading.value = true;
    try {
      const detail = await getAgreementSignRecordDetailApi(id);
      detailData.value = detail;
      // 协议名称反查失败不阻塞主流程
      getAgreementDetailApi(detail.agreementId)
        .then((agreement) => {
          agreementName.value = agreement.name || '-';
        })
        .catch(() => {
          agreementName.value = '-';
        });
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">签署信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">协议</div>
          <div class="mt-1 break-all text-sm">{{ agreementName }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">签署用户</div>
          <div class="mt-1 break-all text-sm">{{ detailData.accountName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">签署平台</div>
          <div class="mt-1 break-all text-sm">{{ detailData.signOs || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">客户端版本</div>
          <div class="mt-1 break-all text-sm">{{ detailData.signVersion || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">签署 IP</div>
          <div class="mt-1 break-all text-sm">{{ detailData.signIp || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">设备指纹</div>
          <div class="mt-1 break-all text-sm">{{ detailData.signFingerprint || '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">签署时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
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
      </div>
      <div class="mt-3 text-xs text-muted-foreground">签署记录为追加日志，一经写入不再修改。</div>
    </section>
  </Spin>
</template>
