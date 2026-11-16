<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, TicketGroupDTO, TicketGroupPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import { getTicketGroupPageApi } from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import TicketGroupUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  name?: string;
  status?: EnableStatus;
}>({
  code: undefined,
  name: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<TicketGroupDTO[]>([]);
const total = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof TicketGroupUpsert>>();

const STATUS_OPTIONS = [
  { label: '启用', value: 'ENABLE' },
  { label: '禁用', value: 'DISABLE' },
];

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '班组编码', width: 140 },
  { dataIndex: 'name', key: 'name', title: '班组名称', minWidth: 160 },
  { dataIndex: 'orgName', key: 'orgName', title: '归属部门', width: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'memberCount', key: 'memberCount', title: '成员数', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 120 },
];

function statusText(status?: string) {
  return status === 'DISABLE' ? '禁用' : '启用';
}

async function loadData() {
  loading.value = true;
  try {
    const { code, name, status } = queryForm;
    const params: TicketGroupPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (code) params.code = code;
    if (name) params.name = name;
    if (status) params.status = status;
    const pageData = await getTicketGroupPageApi(params);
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
  queryForm.code = undefined;
  queryForm.name = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: TicketGroupDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(loadData);
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">班组管理：维护值班组/责任组及其成员（一人可属多组）</span>
      </template>
      <Form.Item label="班组编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入班组编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="班组名称" name="name">
        <Input
          v-model:value="queryForm.name"
          allow-clear
          class="w-44"
          placeholder="请输入班组名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="STATUS_OPTIONS"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增班组</Button>
      </template>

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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="(record as TicketGroupDTO).status === 'DISABLE' ? 'default' : 'success'">
              {{ statusText((record as TicketGroupDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'memberCount'">
            {{ (record as TicketGroupDTO).members?.length ?? 0 }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as TicketGroupDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openEdit(record as TicketGroupDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增班组' : '修改班组'"
      width="560px"
    >
      <TicketGroupUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
