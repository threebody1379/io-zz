<script setup lang="ts">
import type { SnsAccountDTO, SnsFanDTO, WebOption } from '#/api';

import { onMounted, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getSnsAccountListApi,
  getSnsFanDetailApi,
  getSnsFanPlatformOptions,
  SNS_FAN_STATUS_OPTIONS,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SnsFanDTO>(null);
const loading = ref(false);

const platformOptions = ref<WebOption[]>([]);
const accountOptions = ref<SnsAccountDTO[]>([]);

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function accountText(id?: number) {
  if (id === undefined) return '-';
  const account = accountOptions.value.find((item) => item.id === id);
  return account ? (account.nickname || account.platformAccountId || String(account.id)) : String(id);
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
      detailData.value = await getSnsFanDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('粉丝详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getSnsFanPlatformOptions().then((options) => {
    platformOptions.value = options;
  });
  getSnsAccountListApi({ limitSize: 200 })
    .then((list) => {
      accountOptions.value = list ?? [];
    })
    .catch(() => {
      accountOptions.value = [];
    });
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">粉丝信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">平台</div>
          <div class="mt-1 break-all text-sm">{{ optionText(platformOptions, detailData.platform) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">所属账号</div>
          <div class="mt-1 break-all text-sm">{{ accountText(detailData.accountId) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">平台粉丝ID</div>
          <div class="mt-1 break-all text-sm">{{ detailData.platformFanId || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">UnionID</div>
          <div class="mt-1 break-all text-sm">{{ detailData.unionId || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">昵称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.nickname || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">关注时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.followTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'FOLLOWED' ? 'success' : 'error'">
              {{ SNS_FAN_STATUS_OPTIONS.find((item) => item.code === detailData?.status)?.name ?? detailData.status }}
            </Tag>
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">头像地址</div>
          <div class="mt-1 break-all text-sm">{{ detailData.avatarUrl || '-' }}</div>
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
