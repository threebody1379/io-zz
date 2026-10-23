<script setup lang="ts">
import type { EnableStatus, MemberAccountDTO, MemberAccountType, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberAccountDetailApi,
  getMemberAccountStatusOptions,
  getMemberAccountTypeOptions,
  getMemberListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberAccountDTO | null>(null);
const loading = ref(false);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 会员ID → 昵称 */
const memberMap = ref<Record<number, string>>({});

function typeText(type?: MemberAccountType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function memberText(memberId?: number) {
  if (memberId === undefined || memberId === null) return '-';
  return memberMap.value[memberId] ?? `会员#${memberId}`;
}

function amountText(amount?: number) {
  return amount === undefined || amount === null ? '-' : String(amount);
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
      const detail = await getMemberAccountDetailApi(id);
      detailData.value = detail;
      // 反查会员昵称（失败不阻塞展示）
      if (detail.memberId) {
        try {
          const members = await getMemberListApi({ ids: [detail.memberId] });
          const map: Record<number, string> = {};
          members.forEach((item) => {
            map[item.id] = item.nickname ?? `会员#${item.id}`;
          });
          memberMap.value = map;
        } catch {
          memberMap.value = {};
        }
      }
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberAccountTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberAccountStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">账户信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">会员</div>
          <div class="mt-1 break-all text-sm">{{ memberText(detailData.memberId) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账户类型</div>
          <div class="mt-1">
            <Tag :color="detailData.type === 'POINTS' ? 'gold' : 'green'">
              {{ typeText(detailData.type) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账户名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">总金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.totalAmount) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">可用金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.availableAmount) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">冻结金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.frozenAmount) }}</div>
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
