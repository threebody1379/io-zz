<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EmailLogDTO,
  EmailLogPageQuery,
  EmailLogStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import { getEmailLogFeatureOptions, getEmailLogPageApi, getEmailLogStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import EmailLogDetail from './detail.vue';

const queryForm = reactive<{
  bizNo?: string;
  bizType?: string;
  ruleCode?: string;
  status?: EmailLogStatus;
}>({
  ruleCode: undefined,
  status: undefined,
  bizType: undefined,
  bizNo: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<EmailLogDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: '日志 ID', width: 90 },
  { dataIndex: 'subject', key: 'subject', title: '主题', width: 220, ellipsis: true },
  { dataIndex: 'ruleCode', key: 'ruleCode', title: '关联规则', width: 180 },
  { dataIndex: 'recipients', key: 'recipients', title: '收件人', width: 220, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'features', key: 'features', title: '发送特性', width: 170 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 120 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150, ellipsis: true },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

function statusText(code?: string) {
  if (!code) {
    return '-';
  }
  return statusOptions.value.find((item) => item.code === code)?.name ?? code;
}

function statusColor(code?: string) {
  switch (code) {
    case 'SENT':
      return 'success';
    case 'FAILED':
      return 'error';
    case 'SENDING':
      return 'processing';
    case 'PENDING':
      return 'warning';
    default:
      return 'default';
  }
}

function featureText(code?: string) {
  if (!code) {
    return '';
  }
  return featureOptions.value.find((item) => item.code === code)?.name ?? code;
}

function ruleName(row: EmailLogDTO) {
  const name = row.rule?.name;
  if (name && name !== row.ruleCode) {
    return name;
  }
  return '';
}

async function loadData() {
  loading.value = true;
  try {
    const { ruleCode, status, bizType, bizNo } = queryForm;
    const params: EmailLogPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (ruleCode) {
      params.ruleCode = ruleCode;
    }
    if (status) {
      params.status = status;
    }
    if (bizType) {
      params.bizType = bizType;
    }
    if (bizNo) {
      params.bizNo = bizNo;
    }
    const pageData = await getEmailLogPageApi(params);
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
  queryForm.ruleCode = undefined;
  queryForm.status = undefined;
  queryForm.bizType = undefined;
  queryForm.bizNo = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: EmailLogDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

onMounted(() => {
  loadData();
  getEmailLogStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getEmailLogFeatureOptions().then((options) => {
    featureOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="规则编码" name="ruleCode">
          <Input v-model:value="queryForm.ruleCode" allow-clear class="w-44" placeholder="规则编码" />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="业务类型" name="bizType">
          <Input v-model:value="queryForm.bizType" allow-clear class="w-36" placeholder="业务类型" />
        </Form.Item>
        <Form.Item label="业务单号" name="bizNo">
          <Input v-model:value="queryForm.bizNo" allow-clear class="w-44" placeholder="业务单号" />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 数据表格 -->
      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'subject'">
            <div class="break-all">{{ (record as EmailLogDTO).subject || '-' }}</div>
          </template>
          <template v-if="column.key === 'ruleCode'">
            <div class="break-all">{{ (record as EmailLogDTO).ruleCode || '-' }}</div>
            <div v-if="ruleName(record as EmailLogDTO)" class="text-xs text-muted-foreground">
              {{ ruleName(record as EmailLogDTO) }}
            </div>
          </template>
          <template v-if="column.key === 'recipients'">
            <span>{{ (record as EmailLogDTO).recipients || '-' }}</span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as EmailLogDTO).status)">
              {{ statusText((record as EmailLogDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'features'">
            <template v-for="f in (record as EmailLogDTO).features ?? []" :key="f">
              <Tag color="blue">{{ featureText(f) }}</Tag>
            </template>
            <span v-if="!((record as EmailLogDTO).features ?? []).length">-</span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as EmailLogDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as EmailLogDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="邮件日志详情" width="720px">
      <EmailLogDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
