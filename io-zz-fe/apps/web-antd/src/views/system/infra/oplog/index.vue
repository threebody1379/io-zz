<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { OplogDTO, OplogPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Space, Table } from 'ant-design-vue';

import { getOplogPageApi } from '#/api';
import { formatDateTime } from '#/utils/time';

import OplogDetail from './detail.vue';

const queryForm = reactive<{
  nameLike?: string;
  serverName?: string;
  traceId?: string;
}>({
  nameLike: undefined,
  serverName: undefined,
  traceId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<OplogDTO[]>([]);
const total = ref(0);

const detailOpen = ref(false);
const detailId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'id', key: 'id', title: '日志 ID', width: 90 },
  { dataIndex: 'name', key: 'name', title: '操作名称', width: 180, ellipsis: true },
  { dataIndex: 'serverName', key: 'serverName', title: '来源服务', width: 140 },
  { dataIndex: 'traceId', key: 'traceId', title: '链路 ID', width: 200, ellipsis: true },
  { dataIndex: 'url', key: 'url', title: '请求路径', width: 220, ellipsis: true },
  { dataIndex: 'ip', key: 'ip', title: '客户端 IP', width: 140 },
  { dataIndex: 'timeCost', key: 'timeCost', title: '耗时', width: 90 },
  { dataIndex: 'opTime', key: 'opTime', title: '操作时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 80 },
];

function timeCostText(cost?: number) {
  return cost === undefined || cost === null ? '-' : `${cost} ms`;
}

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, serverName, traceId } = queryForm;
    const params: OplogPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (serverName) {
      params.serverName = serverName;
    }
    if (traceId) {
      params.traceId = traceId;
    }
    const pageData = await getOplogPageApi(params);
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
  queryForm.serverName = undefined;
  queryForm.traceId = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: OplogDTO) {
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
        <Form.Item label="操作名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-48"
            placeholder="请输入操作名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="来源服务" name="serverName">
          <Input
            v-model:value="queryForm.serverName"
            allow-clear
            class="w-44"
            placeholder="来源服务"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="链路 ID" name="traceId">
          <Input
            v-model:value="queryForm.traceId"
            allow-clear
            class="w-56"
            placeholder="traceId"
            @press-enter="handleSearch"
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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'name'">
            <span :title="(record as OplogDTO).name || '-'">
              {{ (record as OplogDTO).name || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'traceId'">
            <span :title="(record as OplogDTO).traceId || '-'">
              {{ (record as OplogDTO).traceId || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'url'">
            <span :title="(record as OplogDTO).url || '-'">
              {{ (record as OplogDTO).url || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'timeCost'">
            {{ timeCostText((record as OplogDTO).timeCost) }}
          </template>
          <template v-if="column.key === 'opTime'">
            {{ formatDateTime((record as OplogDTO).opTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as OplogDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="操作日志详情" width="720px">
      <OplogDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
