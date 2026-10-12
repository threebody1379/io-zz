<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { SmsMsgDTO, SmsMsgPageQuery, SmsMsgStatus, WebOption } from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Modal, Select, Space, Table, Tag, message } from 'ant-design-vue';

import { batchSendSmsMsgApi, getSmsMsgPageApi, getSmsMsgStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import SmsMsgDetail from './detail.vue';

const queryForm = reactive<{
  bizType?: string;
  mobile?: string;
  status?: SmsMsgStatus;
  templateCode?: string;
}>({
  templateCode: undefined,
  mobile: undefined,
  status: undefined,
  bizType: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<SmsMsgDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();

/** 多选：批量重发 */
const selectedRowKeys = ref<(string | number)[]>([]);
const selectedRows = ref<SmsMsgDTO[]>([]);
const batchSending = ref(false);

/** 允许重发的状态：处理中 / 发送失败 */
const RESENDABLE_STATUS: SmsMsgStatus[] = ['PROCESSING', 'FAILED'];

const rowSelection = computed(() => ({
  selectedRowKeys: selectedRowKeys.value,
  onChange: (keys: (string | number)[], rows: SmsMsgDTO[]) => {
    selectedRowKeys.value = keys;
    selectedRows.value = rows;
  },
}));

const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: '消息 ID', width: 90 },
  { dataIndex: 'mobile', key: 'mobile', title: '手机号', width: 140 },
  { dataIndex: 'templateText', key: 'templateText', title: '关联模板', width: 180, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'content', key: 'content', title: '短信内容', width: 260, ellipsis: true },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150, ellipsis: true },
  { dataIndex: 'sendTime', key: 'sendTime', title: '发送时间', width: 180 },
  { dataIndex: 'reportTime', key: 'reportTime', title: '回执时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 160,
  },
];

function statusText(status?: SmsMsgStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: SmsMsgStatus) {
  switch (status) {
    case 'RECEIVED':
      return 'success';
    case 'FAILED':
      return 'error';
    case 'UNRECEIVED':
      return 'warning';
    case 'DELIVERED':
      return 'blue';
    case 'PROCESSING':
      return 'processing';
    default:
      return 'default';
  }
}

function templateText(row: SmsMsgDTO) {
  const name = row.template?.name;
  if (row.templateCode) {
    return name && name !== row.templateCode
      ? `${name}（${row.templateCode}）`
      : row.templateCode;
  }
  return name ?? '-';
}

async function loadData() {
  loading.value = true;
  try {
    const { templateCode, mobile, status, bizType } = queryForm;
    const params: SmsMsgPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (templateCode) {
      params.templateCode = templateCode;
    }
    if (mobile) {
      params.mobile = mobile;
    }
    if (status) {
      params.status = status;
    }
    if (bizType) {
      params.bizType = bizType;
    }
    const pageData = await getSmsMsgPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.templateCode = undefined;
  queryForm.mobile = undefined;
  queryForm.status = undefined;
  queryForm.bizType = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: SmsMsgDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 批量重发：仅允许处理中 / 失败的记录 */
function handleBatchSend() {
  if (selectedRows.value.length === 0) {
    message.warning('请先选择要发送的短信记录');
    return;
  }
  const invalid = selectedRows.value.filter(
    (row) => !RESENDABLE_STATUS.includes(row.status as SmsMsgStatus),
  );
  if (invalid.length > 0) {
    message.warning('仅支持重发「处理中」或「发送失败」的记录');
    return;
  }
  Modal.confirm({
    title: `确认批量重发 ${selectedRows.value.length} 条短信？`,
    content: '将调用后端重新发送所选记录（仅处理中 / 发送失败状态）。',
    okText: '发送',
    onOk: async () => {
      batchSending.value = true;
      try {
        const ids = selectedRows.value.map((row) => row.id as number);
        await batchSendSmsMsgApi({ ids });
        message.success('批量重发请求已提交');
        selectedRowKeys.value = [];
        selectedRows.value = [];
        loadData();
      } finally {
        batchSending.value = false;
      }
    },
  });
}

/** 单条重发：仅处理中 / 失败可发送 */
function handleSend(row: SmsMsgDTO) {
  Modal.confirm({
    title: '确认重发该条短信？',
    content: `将调用后端重新发送（手机号：${row.mobile ?? '-'}）。`,
    okText: '发送',
    onOk: async () => {
      await batchSendSmsMsgApi({ ids: [row.id as number] });
      message.success('重发请求已提交');
      loadData();
    },
  });
}

onMounted(() => {
  loadData();
  getSmsMsgStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="模板编码" name="templateCode">
          <Input
            v-model:value="queryForm.templateCode"
            allow-clear
            class="w-44"
            placeholder="模板编码"
          />
        </Form.Item>
        <Form.Item label="手机号" name="mobile">
          <Input v-model:value="queryForm.mobile" allow-clear class="w-44" placeholder="接收手机号" />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-40"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="业务类型" name="bizType">
          <Input v-model:value="queryForm.bizType" allow-clear class="w-40" placeholder="业务类型" />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 批量操作 -->
      <div class="mb-3 mt-4 flex items-center justify-between border-t border-muted pt-3">
        <div class="flex items-center gap-3">
          <Button
            :disabled="selectedRowKeys.length === 0"
            :loading="batchSending"
            type="primary"
            @click="handleBatchSend"
          >
            批量发送<span v-if="selectedRowKeys.length">（{{ selectedRowKeys.length }}）</span>
          </Button>
          <span class="text-xs text-muted-foreground">仅支持重发「处理中 / 发送失败」的记录</span>
        </div>
      </div>

      <!-- 数据表格 -->
      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :row-selection="rowSelection"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        :scroll="{ x: 1500 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'templateText'">
            <span :title="templateText(record as SmsMsgDTO)">
              {{ templateText(record as SmsMsgDTO) }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as SmsMsgDTO).status)">
              {{ statusText((record as SmsMsgDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'content'">
            <span :title="(record as SmsMsgDTO).content || '-'">
              {{ (record as SmsMsgDTO).content || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'sendTime'">
            {{ formatDateTime((record as SmsMsgDTO).sendTime) }}
          </template>
          <template v-if="column.key === 'reportTime'">
            {{ formatDateTime((record as SmsMsgDTO).reportTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as SmsMsgDTO)">
                详情
              </Button>
              <Button
                v-if="RESENDABLE_STATUS.includes((record as SmsMsgDTO).status as SmsMsgStatus)"
                size="small"
                type="link"
                @click="handleSend(record as SmsMsgDTO)"
              >
                发送
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="短信记录详情" width="720px">
      <SmsMsgDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
