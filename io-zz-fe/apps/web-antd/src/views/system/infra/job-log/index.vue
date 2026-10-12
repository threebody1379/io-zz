<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { JobLogDTO, JobLogPageQuery, JobRunStatus } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import { getJobLogPageApi } from '#/api';
import { formatDateTime } from '#/utils/time';

import JobLogDetail from './detail.vue';

const queryForm = reactive<{
  nameLike?: string;
  status?: JobRunStatus;
}>({
  nameLike: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<JobLogDTO[]>([]);
const total = ref(0);

const detailOpen = ref(false);
const detailId = ref<number>();

const statusOptions: { label: string; value: JobRunStatus }[] = [
  { label: '成功', value: 'SUCCESS' },
  { label: '失败', value: 'FAIL' },
];

/** 状态 Tag 颜色 */
function statusColor(status?: JobRunStatus) {
  switch (status) {
    case 'SUCCESS':
      return 'success';
    case 'FAIL':
      return 'error';
    default:
      return 'default';
  }
}

/** 状态中文文案 */
function statusText(status?: JobRunStatus) {
  return statusOptions.find((o) => o.value === status)?.label ?? (status || '-');
}

const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: '日志 ID', width: 90 },
  { dataIndex: 'name', key: 'name', title: '任务名称', width: 200, ellipsis: true },
  { dataIndex: 'serverName', key: 'serverName', title: '来源服务', width: 140, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '执行状态', width: 100 },
  { dataIndex: 'startTime', key: 'startTime', title: '开始时间', width: 180 },
  { dataIndex: 'endTime', key: 'endTime', title: '结束时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 80 },
];

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, status } = queryForm;
    const params: JobLogPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getJobLogPageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: JobLogDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="任务名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入任务名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="执行状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-40"
            placeholder="执行状态"
            :options="statusOptions"
            @change="handleSearch"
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
        :scroll="{ x: 1100 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'name'">
            <span :title="(record as JobLogDTO).name || '-'">
              {{ (record as JobLogDTO).name || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'serverName'">
            <span :title="(record as JobLogDTO).serverName || '-'">
              {{ (record as JobLogDTO).serverName || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as JobLogDTO).status)">
              {{ statusText((record as JobLogDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'startTime'">
            {{ formatDateTime((record as JobLogDTO).startTime) }}
          </template>
          <template v-if="column.key === 'endTime'">
            {{ formatDateTime((record as JobLogDTO).endTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as JobLogDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="任务运行日志详情" width="820px">
      <JobLogDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
