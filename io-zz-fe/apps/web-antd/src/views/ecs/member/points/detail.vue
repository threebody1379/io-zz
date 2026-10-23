<script setup lang="ts">
import type {
  MemberAccountDTO,
  MemberAccountTransDirection,
  MemberAccountTransDTO,
  MemberDTO,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberAccountListApi,
  getMemberAccountTransDetailApi,
  getMemberAccountTransDirectionOptions,
  getMemberListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberAccountTransDTO | null>(null);
const loading = ref(false);
const directionOptions = ref<WebOption[]>([]);

/** 会员ID → 昵称 */
const memberMap = ref<Record<number, string>>({});
/** 账户ID → 账户 */
const accountMap = ref<Record<number, MemberAccountDTO>>({});

function directionText(direction?: MemberAccountTransDirection) {
  return (
    directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-'
  );
}

function memberText(memberId?: number) {
  if (memberId === undefined || memberId === null) return '-';
  return memberMap.value[memberId] ?? `会员#${memberId}`;
}

function accountText(accountId?: number) {
  if (accountId === undefined || accountId === null) return '-';
  const account = accountMap.value[accountId];
  return account?.name || (account ? '积分账户' : `账户#${accountId}`);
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
      const detail = await getMemberAccountTransDetailApi(id);
      detailData.value = detail;
      // 反查会员昵称与账户名称（失败不阻塞展示）
      const memberIds = detail.memberId ? [detail.memberId] : [];
      const accountIds = detail.accountId ? [detail.accountId] : [];
      const [members, accounts] = await Promise.all([
        memberIds.length > 0
          ? getMemberListApi({ ids: memberIds }).catch(() => [] as MemberDTO[])
          : Promise.resolve([] as MemberDTO[]),
        accountIds.length > 0
          ? getMemberAccountListApi({ ids: accountIds }).catch(() => [] as MemberAccountDTO[])
          : Promise.resolve([] as MemberAccountDTO[]),
      ]);
      const memberNames: Record<number, string> = {};
      members.forEach((item) => {
        memberNames[item.id] = item.nickname ?? `会员#${item.id}`;
      });
      const accountsById: Record<number, MemberAccountDTO> = {};
      accounts.forEach((item) => {
        accountsById[item.id] = item;
      });
      memberMap.value = memberNames;
      accountMap.value = accountsById;
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberAccountTransDirectionOptions().then((options) => {
  directionOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">交易信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">会员</div>
          <div class="mt-1 break-all text-sm">{{ memberText(detailData.memberId) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账户</div>
          <div class="mt-1 break-all text-sm">{{ accountText(detailData.accountId) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">交易流水号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.transNo || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">交易方向</div>
          <div class="mt-1">
            <Tag :color="detailData.direction === 'IN' ? 'success' : 'error'">
              {{ directionText(detailData.direction) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">交易金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.amount) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">业务类型</div>
          <div class="mt-1 break-all text-sm">{{ detailData.bizType || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">业务单号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.bizNo || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">摘要</div>
          <div class="mt-1 break-all text-sm">{{ detailData.summary || '-' }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">交易后金额快照</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">交易后可用金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.afterAvailable) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">交易后冻结金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.afterFrozen) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">交易后总金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.afterTotal) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">交易时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.transTime) }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">备注</div>
          <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
        </div>
      </div>
    </section>
  </Spin>
</template>
