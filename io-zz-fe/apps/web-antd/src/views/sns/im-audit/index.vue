<script setup lang="ts">
import type { ImConversationDTO, ImMessageDTO } from '#/api';

import { computed, onMounted, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';
import { IconifyIcon } from '@vben/icons';

import { Button, Empty, Input as AInput, Tag } from 'ant-design-vue';

import {
  getImAccountOptionsApi,
  getImAuditConversationListApi,
  getImAuditMessagePageApi,
  getImGroupListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import ChatMessageItem from '../im/components/ChatMessageItem.vue';

const PAGE_SIZE = 50;

const keyword = ref('');
const conversations = ref<ImConversationDTO[]>([]);
const accountNames = ref(new Map<number, string>());
const groupNames = ref(new Map<number, string>());
const selectedId = ref<number>();
const messages = ref<ImMessageDTO[]>([]);
const page = ref(1);
const total = ref(0);
const loading = ref(false);

const selectedConversation = computed(() =>
  conversations.value.find((item) => item.id === selectedId.value),
);
const filteredConversations = computed(() => {
  const value = keyword.value.trim().toLowerCase();
  const list = value
    ? conversations.value.filter((item) => conversationTitle(item).toLowerCase().includes(value))
    : [...conversations.value];
  return list.sort((a, b) => {
    const pinnedDiff = Number(Boolean(b.pinned)) - Number(Boolean(a.pinned));
    if (pinnedDiff) {
      return pinnedDiff;
    }
    return Date.parse(b.lastMessageTime || '') - Date.parse(a.lastMessageTime || '');
  });
});
const messageRows = computed(() => {
  let previous: ImMessageDTO | undefined;
  return messages.value.map((current) => {
    const currentTime = current.sendTime ? Date.parse(current.sendTime) : 0;
    const previousTime = previous?.sendTime ? Date.parse(previous.sendTime) : 0;
    const showTime = !previousTime || currentTime - previousTime > 5 * 60 * 1000;
    previous = current;
    return { message: current, showTime };
  });
});

function accountName(id?: number) {
  if (!id) {
    return '未知账号';
  }
  return accountNames.value.get(id) || `账号 ${id}`;
}

function conversationTitle(item: ImConversationDTO) {
  if (item.type === 'GROUP') {
    return groupNames.value.get(item.groupId ?? 0) || `群聊 #${item.groupId}`;
  }
  return `${accountName(item.accountA)} ↔ ${accountName(item.accountB)}`;
}

function conversationAvatar(item: ImConversationDTO) {
  return conversationTitle(item).slice(0, 1).toUpperCase();
}

// 审计视角没有“自己”：单聊固定把归一化后的 accountA 放右侧，群聊统一放左侧
function isMine(message: ImMessageDTO) {
  return (
    selectedConversation.value?.type === 'PRIVATE'
    && message.senderId === selectedConversation.value?.accountA
  );
}

async function loadMessages(reset = true) {
  if (!selectedId.value) {
    return;
  }
  loading.value = true;
  try {
    const currentPage = reset ? 1 : page.value + 1;
    const result = await getImAuditMessagePageApi({
      conversationId: selectedId.value,
      page: currentPage,
      pageSize: PAGE_SIZE,
      sort: ['id__ASC'],
    });
    page.value = result.current ?? currentPage;
    total.value = result.total ?? 0;
    messages.value = reset ? result.records : [...messages.value, ...result.records];
  } finally {
    loading.value = false;
  }
}

watch(selectedId, () => {
  messages.value = [];
  page.value = 1;
  total.value = 0;
  void loadMessages(true);
});

onMounted(async () => {
  const [accounts, groups, list] = await Promise.allSettled([
    getImAccountOptionsApi(),
    getImGroupListApi({ limitSize: 200 }),
    getImAuditConversationListApi({ limitSize: 500 }),
  ]);
  if (accounts.status === 'fulfilled') {
    const names = new Map<number, string>();
    accounts.value.forEach((item) => {
      if (item.id != null) {
        names.set(item.id, item.nickName || item.accountName || `账号 ${item.id}`);
      }
    });
    accountNames.value = names;
  }
  if (groups.status === 'fulfilled') {
    const names = new Map<number, string>();
    groups.value.forEach((item) => {
      if (item.id != null) {
        names.set(item.id, item.name || `群聊 #${item.id}`);
      }
    });
    groupNames.value = names;
  }
  if (list.status === 'fulfilled') {
    conversations.value = list.value;
  }
});
</script>

<template>
  <Page>
    <div class="flex h-[calc(100vh-180px)] min-h-[560px] gap-3">
      <div class="flex w-[300px] shrink-0 flex-col overflow-hidden rounded-lg border border-border bg-card">
        <div class="flex items-center justify-between border-b border-border px-3 py-3">
          <span class="text-sm font-semibold">会话列表</span>
          <Tag>{{ conversations.length }}</Tag>
        </div>
        <div class="px-3 py-2">
          <AInput v-model:value="keyword" allow-clear placeholder="搜索会话">
            <template #prefix>
              <IconifyIcon icon="lucide:search" class="text-base text-text-tertiary" />
            </template>
          </AInput>
        </div>
        <div class="min-h-0 flex-1 overflow-auto">
          <button
            v-for="item in filteredConversations"
            :key="item.id"
            type="button"
            class="flex w-full items-center gap-2 border-b border-border/60 px-3 py-2.5 text-left hover:bg-muted"
            :class="item.id === selectedId ? 'bg-primary/5' : ''"
            @click="selectedId = item.id"
          >
            <span
              class="flex size-9 shrink-0 items-center justify-center rounded-full bg-primary text-sm font-medium text-white"
            >
              {{ conversationAvatar(item) }}
            </span>
            <span class="min-w-0 flex-1">
              <span class="block truncate text-sm">{{ conversationTitle(item) }}</span>
              <span class="block truncate text-[11px] text-text-tertiary">
                {{ item.type === 'GROUP' ? '群聊' : '单聊' }} ·
                {{ item.lastMessageTime ? formatDateTime(item.lastMessageTime) : '暂无消息' }}
              </span>
            </span>
          </button>
          <Empty
            v-if="filteredConversations.length === 0"
            description="暂无会话"
            :image-size="56"
          />
        </div>
      </div>

      <div class="flex min-w-0 flex-1 flex-col overflow-hidden rounded-lg border border-border bg-card">
        <template v-if="selectedConversation">
          <div class="flex items-center justify-between border-b border-border px-4 py-3">
            <div class="min-w-0">
              <div class="truncate text-sm font-semibold">{{ conversationTitle(selectedConversation) }}</div>
              <div class="text-[11px] text-text-tertiary">
                {{ selectedConversation.type === 'GROUP' ? '群聊' : '单聊' }}
              </div>
            </div>
            <span class="text-xs text-text-tertiary">共 {{ total }} 条</span>
          </div>

          <div class="min-h-0 flex-1 space-y-2 overflow-auto bg-muted/30 px-4 py-4">
            <ChatMessageItem
              v-for="row in messageRows"
              :key="row.message.id || row.message.clientMsgId"
              :message="row.message"
              :mine="isMine(row.message)"
              :group="selectedConversation.type === 'GROUP'"
              :show-read-status="false"
              :show-time="row.showTime"
            />
            <Empty
              v-if="messageRows.length === 0 && !loading"
              description="暂无聊天记录"
              :image-size="56"
            />
          </div>

          <div class="flex items-center justify-between border-t border-border px-4 py-2 text-xs">
            <span class="text-text-tertiary">按时间正序展示原始消息</span>
            <Button
              v-if="messages.length < total"
              type="link"
              size="small"
              :loading="loading"
              @click="loadMessages(false)"
            >
              加载更多
            </Button>
          </div>
        </template>
        <div v-else class="flex h-full items-center justify-center text-sm text-text-tertiary">
          请选择左侧会话查看聊天记录
        </div>
      </div>
    </div>
  </Page>
</template>
