<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { TicketCategoryOption, WebOption, TicketDTO, TicketPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  autoAssignTicketApi,
  claimTicketApi,
  getTicketCategoryOptions,
  getTicketPageApi,
  getTicketPriorityOptions,
  getTicketSlaLevelOptions,
  getTicketStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import TicketDetail from './detail.vue';
import TicketUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  bizType?: string;
  bizNo?: string;
  title?: string;
  categoryId?: number;
  priority?: string;
  status?: string;
  slaLevel?: string;
}>({
  code: undefined,
  bizType: undefined,
  bizNo: undefined,
  title: undefined,
  categoryId: undefined,
  priority: undefined,
  status: undefined,
  slaLevel: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<TicketDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const slaLevelOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof TicketUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '工单编号', width: 140 },
  { dataIndex: 'title', key: 'title', title: '标题', minWidth: 160 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150 },
  { dataIndex: 'typeName', key: 'typeName', title: '工单类型', width: 110 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'slaLevel', key: 'slaLevel', title: 'SLA', width: 90 },
  { dataIndex: 'resolveDeadline', key: 'resolveDeadline', title: '解决截止', width: 180 },
  { dataIndex: 'handleWorkGroupName', key: 'handleWorkGroupName', title: '处理工作组', width: 110 },
  { dataIndex: 'assigneeName', key: 'assigneeName', title: '处理人', width: 110 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 220 },
];

function optText(options: Array<WebOption | TicketCategoryOption>, code?: string | number) {
  return options.find((item) => item.code === code)?.name ?? (code ?? '-');
}

function statusColor(status?: string) {
  if (status === 'RESOLVED') return 'success';
  if (status === 'PROCESSING' || status === 'APPROVING') return 'processing';
  return 'default';
}

function slaLevelColor(level?: string) {
  if (level === 'BREACH' || level === 'MISSED') return 'error';
  if (level === 'URGENT') return 'warning';
  if (level === 'WARN') return 'orange';
  if (level === 'MET') return 'success';
  return 'default';
}

/** 认领：派到启用工作组且未指派处理人时可认领 */
async function handleClaim(row: TicketDTO) {
  if (!row.id) return;
  try {
    await claimTicketApi(row.id);
    message.success('认领成功');
    loadData();
  } catch {
    /* 接口已提示 */
  }
}

/** 自动分派：按最少工单优先从工作组中选择处理人 */
async function handleAutoAssign(row: TicketDTO) {
  if (!row.id) return;
  try {
    const result = await autoAssignTicketApi(row.id, {
      strategy: 'LEAST_LOAD',
    });
    message.success(`已自动分配给 ${result.ticket.assigneeName ?? '处理人'}`);
    loadData();
  } catch {
    /* 接口已提示 */
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, bizType, bizNo, title, categoryId, priority, status, slaLevel } = queryForm;
    const params: TicketPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (code) params.code = code;
    if (bizType) params.bizType = bizType;
    if (bizNo) params.bizNo = bizNo;
    if (title) params.title = title;
    if (categoryId) params.categoryId = categoryId;
    if (priority) params.priority = priority;
    if (status) params.status = status;
    if (slaLevel) params.slaLevel = slaLevel;
    const pageData = await getTicketPageApi(params);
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
  queryForm.bizType = undefined;
  queryForm.bizNo = undefined;
  queryForm.title = undefined;
  queryForm.categoryId = undefined;
  queryForm.priority = undefined;
  queryForm.status = undefined;
  queryForm.slaLevel = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: TicketDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: TicketDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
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
  getTicketStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getTicketSlaLevelOptions().then((options) => {
    slaLevelOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">工单系统：建单、流转与统计</span>
      </template>
      <Form.Item label="工单编号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-48"
          placeholder="请输入工单编号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="业务类型" name="bizType">
        <Input
          v-model:value="queryForm.bizType"
          allow-clear
          class="w-36"
          placeholder="如 ORDER"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="业务单号" name="bizNo">
        <Input
          v-model:value="queryForm.bizNo"
          allow-clear
          class="w-48"
          placeholder="请输入业务单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="标题" name="title">
        <Input
          v-model:value="queryForm.title"
          allow-clear
          class="w-48"
          placeholder="请输入标题"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="分类" name="categoryId">
        <Select
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-36"
          placeholder="请选择分类"
          :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <Select
          v-model:value="queryForm.priority"
          allow-clear
          class="w-36"
          placeholder="请选择优先级"
          :options="priorityOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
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
      <Form.Item label="SLA" name="slaLevel">
        <Select
          v-model:value="queryForm.slaLevel"
          allow-clear
          class="w-32"
          placeholder="全部SLA状态"
          :options="slaLevelOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增工单</Button>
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
            {{ optText(categoryOptions, (record as TicketDTO).categoryId) }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ optText(priorityOptions, (record as TicketDTO).priority) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as TicketDTO).status)">
              {{ optText(statusOptions, (record as TicketDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'slaLevel'">
            <Tag v-if="(record as TicketDTO).sla?.level" :color="slaLevelColor((record as TicketDTO).sla?.level)">
              {{ optText(slaLevelOptions, (record as TicketDTO).sla?.level) }}
            </Tag>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'resolveDeadline'">
            {{ formatDateTime((record as TicketDTO).sla?.resolveDeadline) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as TicketDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as TicketDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as TicketDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as TicketDTO)">修改</Button>
              <Button
                v-if="
                  (record as TicketDTO).status === 'PENDING' &&
                  (record as TicketDTO).handleWorkGroupId &&
                  !(record as TicketDTO).assigneeId
                "
                size="small"
                type="link"
                @click="handleClaim(record as TicketDTO)"
              >
                认领
              </Button>
              <Button
                v-if="
                  (record as TicketDTO).status === 'PENDING' &&
                  (record as TicketDTO).handleWorkGroupId &&
                  !(record as TicketDTO).assigneeId
                "
                size="small"
                type="link"
                @click="handleAutoAssign(record as TicketDTO)"
              >
                自动分配
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="工单详情" width="560px">
      <TicketDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增工单' : '修改工单'"
      width="520px"
    >
      <TicketUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
