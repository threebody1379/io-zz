<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SnsAccountDTO,
  SnsConversationDTO,
  SnsConversationPageQuery,
  SnsConversationStatus,
  SnsMessageDTO,
  SnsMessageDirection,
  SnsMessagePlatform,
  SnsMessageType,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Col,
  Form,
  Input,
  message,
  Row,
  Select,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getSnsAccountListApi,
  getSnsConversationPageApi,
  getSnsMessagePageApi,
  getSnsMessagePlatformOptions,
  readSnsConversationApi,
  replySnsMessageApi,
  SNS_CONVERSATION_STATUS_OPTIONS,
  SNS_MESSAGE_DIRECTION_OPTIONS,
  SNS_MESSAGE_TYPE_OPTIONS,
  syncSnsMessagesApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

/** 会话查询表单 */
const queryForm = reactive<{
  accountId?: number;
  platform?: SnsMessagePlatform;
  status?: SnsConversationStatus;
  /** Select 只接受字符串值，提交时转换为布尔 */
  unreadOnly?: 'Y';
  platformFanId?: string;
}>({
  accountId: undefined,
  platform: undefined,
  status: undefined,
  unreadOnly: undefined,
  platformFanId: undefined,
});

const conversationPager = reactive({ current: 1, pageSize: 10 });
const conversationLoading = ref(false);
const conversations = ref<SnsConversationDTO[]>([]);
const conversationTotal = ref(0);
const selectedId = ref<number>();

const messageLoading = ref(false);
const messages = ref<SnsMessageDTO[]>([]);
const replyContent = ref('');
const replying = ref(false);
const syncing = ref(false);

const platformOptions = ref<WebOption[]>([]);
const accountOptions = ref<SnsAccountDTO[]>([]);

const accountMap = computed(() =>
  new Map(accountOptions.value.map((item) => [item.id, item])),
);
const selectedConversation = computed(() =>
  conversations.value.find((item) => item.id === selectedId.value),
);

const columns: TableColumnsType = [
  { dataIndex: 'platformFanId', key: 'platformFanId', title: '对端粉丝ID', minWidth: 180 },
  { dataIndex: 'lastMessage', key: 'lastMessage', title: '最近消息', minWidth: 220 },
  { dataIndex: 'unreadCount', key: 'unreadCount', title: '未读', width: 80 },
  { dataIndex: 'lastMessageTime', key: 'lastMessageTime', title: '最近时间', width: 180 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function accountText(id?: number) {
  if (id === undefined) return '-';
  const account = accountMap.value.get(id);
  return account ? (account.nickname || account.platformAccountId || String(account.id)) : String(id);
}

/** 加载会话列表（只传有值字段） */
async function loadConversations() {
  conversationLoading.value = true;
  try {
    const params: SnsConversationPageQuery = {
      page: conversationPager.current,
      pageSize: conversationPager.pageSize,
    };
    if (queryForm.accountId) params.accountId = queryForm.accountId;
    if (queryForm.platform) params.platform = queryForm.platform;
    if (queryForm.status) params.status = queryForm.status;
    if (queryForm.unreadOnly === 'Y') params.unreadOnly = true;
    if (queryForm.platformFanId?.trim()) params.platformFanId = queryForm.platformFanId.trim();
    const pageData = await getSnsConversationPageApi(params);
    conversations.value = pageData.records ?? [];
    conversationTotal.value = pageData.total ?? 0;
  } finally {
    conversationLoading.value = false;
  }
}

async function loadMessages() {
  if (selectedId.value === undefined) {
    messages.value = [];
    return;
  }
  messageLoading.value = true;
  try {
    const pageData = await getSnsMessagePageApi({
      conversationId: selectedId.value,
      page: 1,
      pageSize: 200,
      sort: ['sendTime__ASC'],
    });
    messages.value = pageData.records ?? [];
  } finally {
    messageLoading.value = false;
  }
}

function handleSearch() {
  conversationPager.current = 1;
  loadConversations();
}

function handleReset() {
  queryForm.accountId = undefined;
  queryForm.platform = undefined;
  queryForm.status = undefined;
  queryForm.unreadOnly = undefined;
  queryForm.platformFanId = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  conversationPager.current = pagination.current ?? 1;
  conversationPager.pageSize = pagination.pageSize ?? 10;
  loadConversations();
}

async function handleSelect(record: SnsConversationDTO) {
  if (record.id === selectedId.value) return;
  selectedId.value = record.id;
  record.unreadCount = 0;
  await loadMessages();
  try {
    await readSnsConversationApi({ id: record.id! });
  } catch {
    // 已读失败不影响消息查看，下次进入仍会重试
  }
}

function customRow(record: SnsConversationDTO) {
  return {
    onClick: () => handleSelect(record),
    class: record.id === selectedId.value ? 'row-selected' : '',
  };
}

async function handleReply() {
  const content = replyContent.value.trim();
  if (!content) {
    message.warning('请输入回复内容');
    return;
  }
  if (selectedId.value === undefined) {
    message.warning('请先选择一个会话');
    return;
  }
  replying.value = true;
  try {
    await replySnsMessageApi({ conversationId: selectedId.value, content });
    replyContent.value = '';
    await Promise.all([loadMessages(), loadConversations()]);
    message.success('回复已发送');
  } finally {
    replying.value = false;
  }
}

/** 微信私信走事件回调；其它支持主动拉取的平台才调用同步接口 */
async function handleSync() {
  if (!queryForm.accountId) {
    message.warning('请先选择要同步的账号');
    return;
  }
  const platform = accountMap.value.get(queryForm.accountId)?.platform;
  if (platform === 'WECHAT' || !platform) {
    message.info('微信私信由公众号事件回调接收，请在公众号后台配置服务器地址');
    return;
  }
  syncing.value = true;
  try {
    const result = await syncSnsMessagesApi({ accountId: queryForm.accountId });
    message.success(`本次拉取 ${result.fetched ?? 0} 条，新增 ${result.inserted ?? 0} 条`);
    await loadConversations();
  } finally {
    syncing.value = false;
  }
}

onMounted(() => {
  loadConversations();
  getSnsMessagePlatformOptions().then((options) => {
    platformOptions.value = options;
  });
  getSnsAccountListApi({ limitSize: 200 }).then((list) => {
    accountOptions.value = list ?? [];
  });
});
</script>

<template>
  <Page content-class="!px-3 !py-4 sm:!px-4">
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          微信私信由公众号事件回调接收（无主动拉取接口），回复走客服消息接口，仅支持近期互动用户
        </span>
      </template>
      <Form.Item label="所属账号" name="accountId">
        <Select
          v-model:value="queryForm.accountId"
          allow-clear
          class="w-full sm:w-48"
          placeholder="请选择账号"
          :options="accountOptions.map((item) => ({ label: item.nickname || item.platformAccountId, value: item.id }))"
        />
      </Form.Item>
      <Form.Item label="平台" name="platform">
        <Select
          v-model:value="queryForm.platform"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择平台"
          :options="platformOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择状态"
          :options="SNS_CONVERSATION_STATUS_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="未读" name="unreadOnly">
        <Select
          v-model:value="queryForm.unreadOnly"
          allow-clear
          class="w-full sm:w-28"
          placeholder="全部"
          :options="[{ label: '仅未读', value: 'Y' }]"
        />
      </Form.Item>
      <Form.Item label="粉丝ID" name="platformFanId">
        <Input
          v-model:value="queryForm.platformFanId"
          allow-clear
          class="w-full sm:w-40"
          placeholder="平台粉丝ID"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <Row :gutter="[12, 12]">
      <Col :xs="24" :lg="10">
        <TableCard>
          <template #actions>
            <Button :loading="syncing" @click="handleSync">同步私信</Button>
          </template>
          <Table
            :columns="columns"
            :custom-row="customRow"
            :data-source="conversations"
            :loading="conversationLoading"
            :pagination="{
              current: conversationPager.current,
              pageSize: conversationPager.pageSize,
              showSizeChanger: true,
              showTotal: (t: number) => `共 ${t} 条`,
              total: conversationTotal,
            }"
            row-key="id"
            :scroll="{ x: 'max-content' }"
            @change="handleTableChange"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'lastMessage'">
                <span class="text-text-tertiary">{{ record.lastMessage || '-' }}</span>
              </template>
              <template v-if="column.key === 'unreadCount'">
                <Tag v-if="record.unreadCount > 0" color="error">{{ record.unreadCount }}</Tag>
                <span v-else>-</span>
              </template>
              <template v-if="column.key === 'lastMessageTime'">
                {{ formatDateTime(record.lastMessageTime) }}
              </template>
              <template v-if="column.key === 'status'">
                {{ optionText(SNS_CONVERSATION_STATUS_OPTIONS, record.status) }}
              </template>
            </template>
          </Table>
        </TableCard>
      </Col>

      <Col :xs="24" :lg="14">
        <Card
          class="h-full"
          :title="selectedConversation ? `与 ${selectedConversation.platformFanId || '粉丝'} 的对话` : '对话详情'"
        >
          <template #extra>
            <span class="text-xs text-text-tertiary">
              {{ selectedConversation ? accountText(selectedConversation.accountId) : '请选择左侧会话' }}
            </span>
          </template>

          <div v-if="!selectedId" class="py-16 text-center text-sm text-text-tertiary">
            请从左侧选择一个会话查看消息
          </div>
          <div v-else>
            <div class="max-h-[52vh] space-y-3 overflow-y-auto">
              <div
                v-for="msg in messages"
                :key="msg.id"
                class="flex"
                :class="msg.direction === 'OUT' ? 'justify-end' : 'justify-start'"
              >
                <div
                  class="max-w-[78%] rounded-lg px-3 py-2 text-sm"
                  :class="msg.direction === 'OUT' ? 'bg-primary text-white' : 'bg-muted'"
                >
                  <div class="mb-1 text-xs opacity-70">
                    {{ optionText(SNS_MESSAGE_DIRECTION_OPTIONS, msg.direction as SnsMessageDirection) }}
                    · {{ optionText(SNS_MESSAGE_TYPE_OPTIONS, msg.messageType as SnsMessageType) }}
                    · {{ formatDateTime(msg.sendTime) }}
                  </div>
                  <div class="whitespace-pre-wrap break-all">{{ msg.content || '-' }}</div>
                </div>
              </div>
            </div>

            <div class="mt-4 border-t border-border pt-3">
              <Input.TextArea
                v-model:value="replyContent"
                :rows="3"
                placeholder="输入回复内容（微信客服消息仅支持文本）"
                :maxlength="2048"
                show-count
              />
              <div class="mt-2 flex justify-end">
                <Button type="primary" :loading="replying" @click="handleReply">发送回复</Button>
              </div>
            </div>
          </div>
        </Card>
      </Col>
    </Row>
  </Page>
</template>

<style scoped>
:deep(.row-selected td) {
  background-color: hsl(var(--primary) / 8%);
}
</style>
