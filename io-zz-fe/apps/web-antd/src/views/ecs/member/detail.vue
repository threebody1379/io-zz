<script setup lang="ts">
import type { EnableStatus, WebOption, MemberDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getMemberDetailApi, getMemberStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | MemberDTO>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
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
      detailData.value = await getMemberDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">会员信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">昵称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.nickname || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">手机号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.phone || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">会员等级</div>
          <div class="mt-1 break-all text-sm">{{ detailData.level ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">积分</div>
          <div class="mt-1 break-all text-sm">{{ detailData.points ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账户余额</div>
          <div class="mt-1 break-all text-sm">{{ detailData.balance ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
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
