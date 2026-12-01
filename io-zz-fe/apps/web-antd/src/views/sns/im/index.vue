<script setup lang="ts">
import type { ImAccountOption, ImConversationDTO, ImMessageDTO } from '#/api';

import { computed, onMounted, onUnmounted, ref } from 'vue';
import { Button, Empty, Input, message, Modal, Select, Tag } from 'ant-design-vue';
import { Page } from '@vben/common-ui';

import {
  addImGroupMembersApi,
  deleteImMessageApi,
  getImAccountOptionsApi,
  recallImMessageApi,
  upsertImGroupApi,
} from '#/api';
import { useImStore } from '#/store';
import { formatDateTime } from '#/utils/time';

const imStore = useImStore();
const text = ref('');
const groupModalOpen = ref(false);
const newGroupName = ref('');
const privateModalOpen = ref(false);
const peerAccountId = ref<number | undefined>();
const accountOptions = ref<ImAccountOption[]>([]);
const memberModalOpen = ref(false);
const memberIdsText = ref('');

const selectedId = computed(() => imStore.activeConversationId);
const selectedConversation = computed(() =>
  imStore.conversations.find((item) => item.id === selectedId.value),
);
const accountSelectOptions = computed(() =>
  accountOptions.value
    .filter((item) => item.id !== imStore.currentAccountId)
    .map((item) => ({
      label: `${item.nickName || item.accountName || item.id}（${item.accountName}）`,
      value: item.id,
    })),
);

onMounted(async () => {
  await imStore.loadConversations();
  imStore.connect();
});

onUnmounted(() => {
  imStore.disconnect();
});

async function handleSelect(conversation: ImConversationDTO) {
  await imStore.selectConversation(conversation.id!);
}

async function handleSend() {
  const value = text.value.trim();
  if (!value) {
    return;
  }
  text.value = '';
  try {
    await imStore.sendMessage(value);
  } catch (error) {
    message.error('发送失败');
  }
}

function handleFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (file) {
    void imStore.sendFile(file);
  }
  input.value = '';
}

async function openPrivateModal() {
  peerAccountId.value = undefined;
  privateModalOpen.value = true;
  try {
    accountOptions.value = await getImAccountOptionsApi();
  } catch {
    message.error('加载账号列表失败');
  }
}

async function startPrivateChat() {
  if (!peerAccountId.value || peerAccountId.value <= 0) {
    message.warning('请选择要聊天的人');
    return;
  }
  try {
    await imStore.startPrivateConversation(peerAccountId.value);
    privateModalOpen.value = false;
    message.success('已打开单聊会话');
  } catch {
    message.error('发起单聊失败，请确认账号存在且属于同一租户');
  }
}

async function handleRecall(msg: ImMessageDTO) {
  if (!msg.id) {
    return;
  }
  try {
    await recallImMessageApi(msg.id);
    await imStore.selectConversation(msg.conversationId!);
  } catch {
    message.error('撤回失败，请确认消息在 5 分钟内且由自己发送');
  }
}

async function handleDelete(msg: ImMessageDTO) {
  if (!msg.conversationId || !msg.id) {
    return;
  }
  try {
    await deleteImMessageApi({
      conversationId: msg.conversationId,
      messageId: msg.id,
      deleteType: 'MESSAGE',
    });
    await imStore.selectConversation(msg.conversationId);
  } catch {
    message.error('删除失败');
  }
}

async function createGroup() {
  if (!newGroupName.value.trim()) {
    return;
  }
  try {
    await upsertImGroupApi({ name: newGroupName.value.trim() });
    message.success('群聊已创建');
    groupModalOpen.value = false;
    newGroupName.value = '';
    await imStore.loadConversations();
  } catch {
    message.error('创建群聊失败');
  }
}

async function addMembers() {
  const ids = memberIdsText.value
    .split(/[,，\s]+/)
    .map((item) => Number(item))
    .filter((item) => Number.isFinite(item) && item > 0);
  if (!selectedConversation.value?.groupId || ids.length === 0) {
    message.warning('请先选择群会话并输入账号ID');
    return;
  }
  try {
    await addImGroupMembersApi({ groupId: selectedConversation.value.groupId, accountIds: ids });
    message.success('已添加成员');
    memberModalOpen.value = false;
    memberIdsText.value = '';
  } catch {
    message.error('添加成员失败，请检查人数上限与账号归属');
  }
}

function isMine(msg: ImMessageDTO) {
  return msg.senderId === imStore.currentAccountId;
}
</script>

<template>
  <Page>
    <div class="flex h-[calc(100vh-220px)] min-h-[520px] gap-3">
      <div class="w-[260px] shrink-0 rounded-lg border bg-card">
        <div class="flex items-center justify-between border-b px-3 py-2">
          <span class="text-sm font-medium">会话</span>
          <Tag :color="imStore.connected ? 'green' : 'default'">
            {{ imStore.connected ? '已连接' : '连接中' }}
          </Tag>
        </div>
        <div class="flex gap-2 px-3 py-2">
          <Button size="small" type="primary" @click="openPrivateModal">单聊</Button>
          <Button size="small" @click="groupModalOpen = true">建群</Button>
          <Button size="small" @click="imStore.loadConversations()">刷新</Button>
        </div>
        <div class="max-h-[calc(100vh-320px)] overflow-auto">
          <button
            v-for="item in imStore.conversations"
            :key="item.id"
            type="button"
            class="block w-full border-b px-3 py-2 text-left text-sm hover:bg-muted"
            :class="item.id === selectedId ? 'bg-primary/10' : ''"
            @click="handleSelect(item)"
          >
            <div class="flex items-center justify-between">
              <span>{{ item.type === 'GROUP' ? '群聊' : '单聊' }} #{{ item.id }}</span>
              <span class="text-xs text-text-tertiary">
                {{ item.lastMessageTime ? formatDateTime(item.lastMessageTime) : '' }}
              </span>
            </div>
            <div class="truncate text-xs text-text-tertiary">
              {{ item.type === 'GROUP' ? `群 ${item.groupId}` : `${item.accountA} ↔ ${item.accountB}` }}
            </div>
          </button>
          <Empty v-if="imStore.conversations.length === 0" description="暂无会话" />
        </div>
      </div>

      <div class="flex flex-1 flex-col rounded-lg border bg-card">
        <div class="flex items-center justify-between border-b px-4 py-2">
          <div class="text-sm font-medium">
            {{ selectedConversation ? `会话 #${selectedConversation.id}` : '请选择会话' }}
          </div>
          <Button
            v-if="selectedConversation?.type === 'GROUP'"
            size="small"
            @click="memberModalOpen = true"
          >
            添加成员
          </Button>
        </div>

        <div class="flex-1 space-y-3 overflow-auto px-4 py-3">
          <div
            v-for="msg in imStore.activeMessages"
            :key="msg.id"
            class="flex flex-col"
            :class="isMine(msg) ? 'items-end' : 'items-start'"
          >
            <div class="mb-1 text-xs text-text-tertiary">
              {{ msg.senderName || msg.senderId }} · {{ formatDateTime(msg.sendTime || '') }}
            </div>
            <div
              class="max-w-[78%] rounded-lg px-3 py-2 text-sm"
              :class="isMine(msg) ? 'bg-primary text-white' : 'bg-muted'"
            >
              <div class="whitespace-pre-wrap break-all">{{ msg.content || '-' }}</div>
              <a
                v-if="msg.ext?.url && ['FILE', 'IMAGE'].includes(msg.messageType || '')"
                :href="String(msg.ext.url)"
                target="_blank"
                rel="noreferrer"
                class="mt-1 block text-xs underline"
              >
                打开文件
              </a>
            </div>
            <div v-if="isMine(msg) && msg.messageType !== 'RECALL'" class="mt-1 flex gap-2 text-xs">
              <Button size="small" type="link" @click="handleRecall(msg)">撤回</Button>
              <Button size="small" type="link" @click="handleDelete(msg)">删除</Button>
            </div>
          </div>
          <Empty v-if="imStore.activeMessages.length === 0" description="暂无消息" />
        </div>

        <div v-if="selectedId" class="flex items-center gap-2 border-t px-4 py-3">
          <Input v-model:value="text" placeholder="输入消息，Enter 发送" @press-enter="handleSend" />
          <label class="cursor-pointer whitespace-nowrap text-sm">
            文件
            <input type="file" class="hidden" @change="handleFileChange" />
          </label>
          <Button type="primary" @click="handleSend">发送</Button>
        </div>
      </div>
    </div>

    <Modal v-model:open="privateModalOpen" title="发起单聊" @ok="startPrivateChat">
      <Select
        v-model:value="peerAccountId"
        show-search
        option-filter-prop="label"
        placeholder="搜索姓名或账号名"
        :options="accountSelectOptions"
        class="w-full"
      />
    </Modal>
    <Modal v-model:open="groupModalOpen" title="新建群聊" @ok="createGroup">
      <Input v-model:value="newGroupName" placeholder="群名称" />
    </Modal>
    <Modal v-model:open="memberModalOpen" title="添加群成员（上限 10 人）" @ok="addMembers">
      <Input v-model:value="memberIdsText" placeholder="账号ID，多个用逗号分隔" />
    </Modal>
  </Page>
</template>
