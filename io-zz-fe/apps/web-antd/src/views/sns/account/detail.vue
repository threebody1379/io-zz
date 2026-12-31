<script setup lang="ts">
import type {
  EnableStatus,
  SnsAccountDTO,
  SnsAccountTypeOption,
  WebOption,
} from '#/api';

import { computed, onMounted, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getSnsAccountDetailApi,
  getSnsAccountPlatformOptions,
  getSnsAccountStatusOptions,
  getSnsAccountTypeOptions,
  resolveSnsAccountConfigFields,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SnsAccountDTO>(null);
const loading = ref(false);

const platformOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<SnsAccountTypeOption[]>([]);

/** 当前账号类型的配置字段（含中文标签） */
const configFields = computed(() =>
  resolveSnsAccountConfigFields(detailData.value?.accountType, typeOptions.value),
);

function optionText(options: Array<{ code: string; name: string }>, code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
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
      detailData.value = await getSnsAccountDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('账号详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getSnsAccountPlatformOptions().then((options) => {
    platformOptions.value = options;
  });
  getSnsAccountStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getSnsAccountTypeOptions().then((options) => {
    typeOptions.value = options;
  });
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">账号信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">平台</div>
          <div class="mt-1 break-all text-sm">{{ optionText(platformOptions, detailData.platform) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账号类型</div>
          <div class="mt-1 break-all text-sm">{{ optionText(typeOptions, detailData.accountType) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">平台账号ID</div>
          <div class="mt-1 break-all text-sm">{{ detailData.platformAccountId || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">AppID</div>
          <div class="mt-1 break-all text-sm">{{ detailData.appId || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">AppSecret</div>
          <div class="mt-1 break-all text-sm">{{ detailData.appSecret || '-' }}（已打码）</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账号昵称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.nickname || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">头像地址</div>
          <div class="mt-1 break-all text-sm">{{ detailData.avatarUrl || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ optionText(statusOptions, detailData.status as EnableStatus) }}
            </Tag>
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">备注</div>
          <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
        </div>
      </div>
    </section>

    <template v-if="detailData && configFields.length">
      <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>
      <section v-if="detailData">
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">平台配置</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div v-for="field in configFields" :key="field.name">
            <div class="text-xs text-muted-foreground">{{ field.meta.label }}</div>
            <div class="mt-1 break-all text-sm">{{ detailData.config?.[field.name] || '-' }}</div>
          </div>
        </div>
      </section>
    </template>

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
  </Spin>
</template>
