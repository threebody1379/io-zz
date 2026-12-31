<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  TicketCategoryOption,
  TicketTypeDTO,
  TicketTypePageQuery,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getTicketCategoryOptions,
  getTicketPriorityOptions,
  getTicketTypePageApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import TypeDetail from './detail.vue';
import TypeUpsert from './upsert.vue';

const STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

const DISPATCH_OPTIONS: WebOption[] = [
  { code: 'MANUAL', name: '人工认领' },
  { code: 'LEAST_LOAD', name: '自动分配（最少工单优先）' },
];

const queryForm = reactive<{
  categoryId?: number;
  code?: string;
  status?: EnableStatus;
}>({
  categoryId: undefined,
  code: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<TicketTypeDTO[]>([]);
const total = ref(0);

const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof TypeUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '类型编码', width: 140, ellipsis: true },
  { dataIndex: 'name', key: 'name', title: '类型名称', width: 140, ellipsis: true },
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 110, ellipsis: true },
  { dataIndex: 'flowTemplateCode', key: 'flowTemplateCode', title: '流程模板', width: 170, ellipsis: true },
  { dataIndex: 'defaultPriority', key: 'defaultPriority', title: '默认优先级', width: 130, ellipsis: true },
  { dataIndex: 'defaultWorkGroupName', key: 'defaultWorkGroupName', title: '默认工作组', width: 130, ellipsis: true },
  { dataIndex: 'defaultDispatchStrategy', key: 'defaultDispatchStrategy', title: '分配策略', width: 210, ellipsis: true },
  { dataIndex: 'sort', key: 'sort', title: '排序', width: 90, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100, ellipsis: true },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 160,
    ellipsis: true,
  },
];

function optText(
  options: Array<TicketCategoryOption | WebOption>,
  code?: number | string,
  emptyText = '-',
) {
  if (code === undefined || code === null) return emptyText;
  return options.find((item) => item.code === code)?.name ?? code;
}

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : status === 'DISABLE' ? 'error' : 'default';
}

async function loadData() {
  loading.value = true;
  try {
    const params: TicketTypePageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (queryForm.code) params.code = queryForm.code;
    if (queryForm.categoryId) params.categoryId = queryForm.categoryId;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getTicketTypePageApi(params);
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
  queryForm.categoryId = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: TicketTypeDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: TicketTypeDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getTicketCategoryOptions().then((options) => {
    categoryOptions.value = options;
  });
  getTicketPriorityOptions().then((options) => {
    priorityOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          工单类型绑定分类、默认处理组、分配策略与审批流程；流程编码需选择已发布的模板。
        </span>
      </template>
      <Form.Item label="类型编码" name="code">
        <Input v-model:value="queryForm.code" allow-clear class="w-40" placeholder="类型编码" />
      </Form.Item>
      <Form.Item label="分类" name="categoryId">
        <Select
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-36"
          placeholder="全部分类"
          :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="全部状态"
          :options="STATUS_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增类型</Button>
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
        :scroll="{ x: 1380 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'categoryId'">
            {{ optText(categoryOptions, (record as TicketTypeDTO).categoryId) }}
          </template>
          <template v-if="column.key === 'defaultPriority'">
            {{ optText(priorityOptions, (record as TicketTypeDTO).defaultPriority) }}
          </template>
          <template v-if="column.key === 'defaultDispatchStrategy'">
            {{ optText(DISPATCH_OPTIONS, (record as TicketTypeDTO).defaultDispatchStrategy) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as TicketTypeDTO).status)">
              {{ optText(STATUS_OPTIONS, (record as TicketTypeDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as TicketTypeDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as TicketTypeDTO)">
                编辑
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="工单类型详情" width="560px">
      <TypeDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">编辑</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增工单类型' : '编辑工单类型'"
      width="520px"
    >
      <TypeUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
