<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  TicketCategoryOption,
  TicketSlaConfigDTO,
  TicketSlaConfigPageQuery,
  TicketSlaConfigUpsertParams,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Form,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getTicketCategoryOptions,
  getTicketPriorityOptions,
  getTicketSlaConfigPageApi,
  upsertTicketSlaConfigApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

const STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

const queryForm = reactive<{
  categoryId?: number;
  priority?: string;
  status?: EnableStatus;
}>({
  categoryId: undefined,
  priority: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<TicketSlaConfigDTO[]>([]);
const total = ref(0);

const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);

const formOpen = ref(false);
const saving = ref(false);
const editForm = reactive<TicketSlaConfigUpsertParams>({
  id: undefined,
  categoryId: undefined,
  priority: undefined,
  responseMinutes: 240,
  resolveMinutes: 1440,
  warnPercent: 70,
  escalatePercent: 90,
  status: 'ENABLE',
});

const columns: TableColumnsType = [
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 120 },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 120 },
  { dataIndex: 'responseMinutes', key: 'responseMinutes', title: '响应时限(分钟)', width: 140 },
  { dataIndex: 'resolveMinutes', key: 'resolveMinutes', title: '解决时限(分钟)', width: 140 },
  { dataIndex: 'warnPercent', key: 'warnPercent', title: '预警阈值', width: 110 },
  { dataIndex: 'escalatePercent', key: 'escalatePercent', title: '升级阈值', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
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
    const params: TicketSlaConfigPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.categoryId) params.categoryId = queryForm.categoryId;
    if (queryForm.priority) params.priority = queryForm.priority;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getTicketSlaConfigPageApi(params);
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
  queryForm.categoryId = undefined;
  queryForm.priority = undefined;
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
    categoryId: undefined,
    priority: undefined,
    responseMinutes: 240,
    resolveMinutes: 1440,
    warnPercent: 70,
    escalatePercent: 90,
    status: 'ENABLE' as EnableStatus,
  });
  formOpen.value = true;
}

function openEdit(row: TicketSlaConfigDTO) {
  Object.assign(editForm, {
    id: row.id,
    categoryId: row.categoryId,
    priority: row.priority,
    responseMinutes: row.responseMinutes,
    resolveMinutes: row.resolveMinutes,
    warnPercent: row.warnPercent,
    escalatePercent: row.escalatePercent,
    status: row.status,
  });
  formOpen.value = true;
}

async function handleSave() {
  if (!editForm.responseMinutes || editForm.responseMinutes <= 0) {
    message.warning('响应时限必须大于0');
    return;
  }
  if (!editForm.resolveMinutes || editForm.resolveMinutes <= 0) {
    message.warning('解决时限必须大于0');
    return;
  }
  if (!editForm.warnPercent || editForm.warnPercent < 1 || editForm.warnPercent >= 100) {
    message.warning('预警阈值必须在1~99之间');
    return;
  }
  if (
    !editForm.escalatePercent ||
    editForm.escalatePercent <= editForm.warnPercent ||
    editForm.escalatePercent >= 100
  ) {
    message.warning('升级阈值必须大于预警阈值且小于100');
    return;
  }
  saving.value = true;
  try {
    await upsertTicketSlaConfigApi({ ...editForm });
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
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          SLA 时限按分类 + 优先级匹配；留空表示兜底配置。
        </span>
      </template>
      <Form.Item label="分类" name="categoryId">
        <Select
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-36"
          placeholder="全部分类"
          :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <Select
          v-model:value="queryForm.priority"
          allow-clear
          class="w-36"
          placeholder="全部优先级"
          :options="priorityOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        <Button type="primary" @click="openCreate">新增配置</Button>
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
            {{ optText(categoryOptions, (record as TicketSlaConfigDTO).categoryId, '全部') }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ optText(priorityOptions, (record as TicketSlaConfigDTO).priority, '全部') }}
          </template>
          <template v-if="column.key === 'warnPercent'">
            {{ (record as TicketSlaConfigDTO).warnPercent }}%
          </template>
          <template v-if="column.key === 'escalatePercent'">
            {{ (record as TicketSlaConfigDTO).escalatePercent }}%
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as TicketSlaConfigDTO).status)">
              {{ optText(STATUS_OPTIONS, (record as TicketSlaConfigDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openEdit(record as TicketSlaConfigDTO)">
                编辑
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Modal
      v-model:open="formOpen"
      :title="editForm.id === undefined ? '新增SLA配置' : '编辑SLA配置'"
      :confirm-loading="saving"
      @ok="handleSave"
    >
      <Form :model="editForm" :label-col="{ span: 7 }" :wrapper-col="{ span: 15 }">
        <Form.Item label="分类">
          <Select
            v-model:value="editForm.categoryId"
            allow-clear
            placeholder="留空匹配所有分类"
            :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="优先级">
          <Select
            v-model:value="editForm.priority"
            allow-clear
            placeholder="留空匹配所有优先级"
            :options="priorityOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="响应时限(分钟)">
          <InputNumber v-model:value="editForm.responseMinutes" :min="1" class="w-full" />
        </Form.Item>
        <Form.Item label="解决时限(分钟)">
          <InputNumber v-model:value="editForm.resolveMinutes" :min="1" class="w-full" />
        </Form.Item>
        <Form.Item label="预警阈值(%)">
          <InputNumber v-model:value="editForm.warnPercent" :min="1" :max="99" class="w-full" />
        </Form.Item>
        <Form.Item label="升级阈值(%)">
          <InputNumber v-model:value="editForm.escalatePercent" :min="1" :max="99" class="w-full" />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="editForm.status"
            :options="STATUS_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
      </Form>
    </Modal>
  </Page>
</template>
