<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  TemplateDTO,
  TicketCategoryOption,
  TicketTypeDTO,
  TicketTypePageQuery,
  TicketTypeUpsertParams,
  WebOption,
  WorkGroupDTO,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getTemplateListApi,
  getTicketCategoryOptions,
  getTicketPriorityOptions,
  getTicketTypePageApi,
  getWorkGroupListApi,
  upsertTicketTypeApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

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
const workGroupOptions = ref<WorkGroupDTO[]>([]);
const templateOptions = ref<TemplateDTO[]>([]);

const formOpen = ref(false);
const saving = ref(false);
const editForm = reactive<TicketTypeUpsertParams>({
  id: undefined,
  code: '',
  name: '',
  description: undefined,
  categoryId: undefined,
  flowTemplateCode: undefined,
  defaultPriority: 'NORMAL',
  defaultWorkGroupId: undefined,
  defaultWorkGroupName: undefined,
  defaultDispatchStrategy: 'MANUAL',
  sort: 0,
  status: 'ENABLE',
});

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '类型编码', width: 140 },
  { dataIndex: 'name', key: 'name', title: '类型名称', width: 140 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 100 },
  { dataIndex: 'flowTemplateCode', key: 'flowTemplateCode', title: '流程模板', width: 160 },
  { dataIndex: 'defaultPriority', key: 'defaultPriority', title: '默认优先级', width: 110 },
  { dataIndex: 'defaultWorkGroupName', key: 'defaultWorkGroupName', title: '默认工作组', width: 130 },
  { dataIndex: 'defaultDispatchStrategy', key: 'defaultDispatchStrategy', title: '分配策略', width: 180 },
  { dataIndex: 'sort', key: 'sort', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 120 },
];

function optText(
  options: Array<WebOption | TicketCategoryOption>,
  code?: string | number,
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

function openCreate() {
  Object.assign(editForm, {
    id: undefined,
    code: '',
    name: '',
    description: undefined,
    categoryId: undefined,
    flowTemplateCode: undefined,
    defaultPriority: 'NORMAL',
    defaultWorkGroupId: undefined,
    defaultWorkGroupName: undefined,
    defaultDispatchStrategy: 'MANUAL',
    sort: 0,
    status: 'ENABLE' as EnableStatus,
  });
  formOpen.value = true;
}

function openEdit(row: TicketTypeDTO) {
  Object.assign(editForm, {
    id: row.id,
    code: row.code,
    name: row.name,
    description: row.description,
    categoryId: row.categoryId,
    flowTemplateCode: row.flowTemplateCode,
    defaultPriority: row.defaultPriority,
    defaultWorkGroupId: row.defaultWorkGroupId,
    defaultWorkGroupName: row.defaultWorkGroupName,
    defaultDispatchStrategy: row.defaultDispatchStrategy,
    sort: row.sort,
    status: row.status,
  });
  formOpen.value = true;
}

function onWorkGroupChange(value: unknown) {
  const id = typeof value === 'number' ? value : undefined;
  editForm.defaultWorkGroupName = workGroupOptions.value.find((g) => g.id === id)?.name;
}

async function handleSave() {
  if (!editForm.code?.trim() || !editForm.name?.trim()) {
    message.warning('请填写类型编码和类型名称');
    return;
  }
  if (!editForm.categoryId) {
    message.warning('请选择工单分类');
    return;
  }
  saving.value = true;
  try {
    await upsertTicketTypeApi({ ...editForm });
    message.success('保存成功');
    formOpen.value = false;
    loadData();
  } finally {
    saving.value = false;
  }
}

onMounted(() => {
  loadData();
  getTicketCategoryOptions().then((options) => {
    categoryOptions.value = options;
  });
  getTicketPriorityOptions().then((options) => {
    priorityOptions.value = options;
  });
  getWorkGroupListApi({ status: 'ENABLE' })
    .then((list) => {
      workGroupOptions.value = list;
    })
    .catch(() => {
      workGroupOptions.value = [];
    });
  getTemplateListApi({ status: 'ENABLED', limitSize: 200 })
    .then((list) => {
      templateOptions.value = list.filter((item) => !!item.flowableDefId);
    })
    .catch(() => {
      templateOptions.value = [];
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
            <Space>
              <Button size="small" type="link" @click="openEdit(record as TicketTypeDTO)">编辑</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Modal
      v-model:open="formOpen"
      :confirm-loading="saving"
      :title="editForm.id ? '编辑工单类型' : '新增工单类型'"
      @ok="handleSave"
    >
      <Form :model="editForm" :label-col="{ span: 6 }" :wrapper-col="{ span: 17 }">
        <Form.Item label="类型编码" required>
          <Input v-model:value="editForm.code" :disabled="!!editForm.id" placeholder="如 FAULT_NETWORK" />
        </Form.Item>
        <Form.Item label="类型名称" required>
          <Input v-model:value="editForm.name" placeholder="如 网络故障" />
        </Form.Item>
        <Form.Item label="归属分类" required>
          <Select
            v-model:value="editForm.categoryId"
            :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="流程模板">
          <Select
            v-model:value="editForm.flowTemplateCode"
            allow-clear
            placeholder="选择已发布的流程模板（可选）"
            :options="templateOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="默认优先级">
          <Select
            v-model:value="editForm.defaultPriority"
            :options="priorityOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="默认工作组">
          <Select
            v-model:value="editForm.defaultWorkGroupId"
            allow-clear
            :options="workGroupOptions.map((item) => ({ label: item.name, value: item.id as number }))"
            @change="onWorkGroupChange"
          />
        </Form.Item>
        <Form.Item label="默认分配策略">
          <Select
            v-model:value="editForm.defaultDispatchStrategy"
            :options="DISPATCH_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="排序">
          <InputNumber v-model:value="editForm.sort" :min="0" class="w-full" />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="editForm.status"
            :options="STATUS_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="类型说明">
          <Input.TextArea v-model:value="editForm.description" :rows="3" />
        </Form.Item>
      </Form>
    </Modal>
  </Page>
</template>
