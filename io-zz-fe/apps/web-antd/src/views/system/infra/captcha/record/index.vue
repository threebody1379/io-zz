<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { CaptchaDTO, CaptchaPageQuery, CaptchaStatus, WebOption } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import { getCaptchaPageApi, getCaptchaStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import CaptchaRecordDetail from './detail.vue';

const queryForm = reactive<{
  recipient?: string;
  ruleCode?: string;
  status?: CaptchaStatus;
}>({
  ruleCode: undefined,
  recipient: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<CaptchaDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);

const STATUS_COLOR: Record<string, string> = {
  PENDING: 'processing',
  USED: 'success',
  EXPIRED: 'default',
};

const detailOpen = ref(false);
const detailId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: '记录 ID', width: 90 },
  { dataIndex: 'recipient', key: 'recipient', title: '接收方', width: 200, ellipsis: true },
  { dataIndex: 'ruleCode', key: 'ruleCode', title: '规则编码', width: 160, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'code', key: 'code', title: '验证码', width: 140 },
  { dataIndex: 'expireTime', key: 'expireTime', title: '过期时间', width: 180 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

function statusText(status?: CaptchaStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: CaptchaStatus) {
  return STATUS_COLOR[status ?? ''] ?? 'default';
}

async function loadData() {
  loading.value = true;
  try {
    const { ruleCode, recipient, status } = queryForm;
    const params: CaptchaPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (ruleCode) {
      params.ruleCode = ruleCode;
    }
    if (recipient) {
      params.recipient = recipient;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getCaptchaPageApi(params);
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
  queryForm.recipient = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: CaptchaDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

onMounted(() => {
  loadData();
  getCaptchaStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="规则编码" name="ruleCode">
          <Input
            v-model:value="queryForm.ruleCode"
            allow-clear
            class="w-44"
            placeholder="规则编码"
          />
        </Form.Item>
        <Form.Item label="接收方" name="recipient">
          <Input v-model:value="queryForm.recipient" allow-clear class="w-44" placeholder="手机号 / 邮箱" />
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
        :scroll="{ x: 1200 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as CaptchaDTO).status)">
              {{ statusText((record as CaptchaDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'code'">
            <span class="font-mono" :title="(record as CaptchaDTO).code || '-'">
              {{ (record as CaptchaDTO).code || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'expireTime'">
            {{ formatDateTime((record as CaptchaDTO).expireTime) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as CaptchaDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as CaptchaDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="验证码记录详情" width="720px">
      <CaptchaRecordDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
