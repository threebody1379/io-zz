<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberInvoiceTitleDTO,
  MemberInvoiceTitlePageQuery,
  MemberInvoiceTitleType,
  WebOption,
} from '#/api/member';

import { reactive, ref, watch } from 'vue';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMemberInvoiceTitlePageApi,
  getMemberInvoiceTitleStatusOptions,
  getMemberInvoiceTitleTypeOptions,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

import MemberInvoiceTitleDetail from '../../invoice/detail.vue';
import MemberInvoiceTitleUpsert from '../../invoice/upsert.vue';

const props = defineProps<{
  /** 会员ID（详情内嵌 Tab，会员固定） */
  memberId: number;
}>();

/** 查询表单（会员固定，仅类型/名称/状态可筛） */
const queryForm = reactive<{
  status?: EnableStatus;
  title?: string;
  type?: MemberInvoiceTitleType;
}>({
  type: undefined,
  title: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 5 });

const loading = ref(false);
const records = ref<MemberInvoiceTitleDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberInvoiceTitleUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'type', key: 'type', title: '抬头类型', width: 100 },
  { dataIndex: 'title', key: 'title', title: '抬头名称', width: 200 },
  { dataIndex: 'taxNo', key: 'taxNo', title: '纳税人识别号', width: 180 },
  { dataIndex: 'features', key: 'features', title: '默认', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

function typeText(type?: MemberInvoiceTitleType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 是否默认抬头（特性位展开包含 DEFAULT） */
function isDefault(record: MemberInvoiceTitleDTO) {
  return record.features?.includes('DEFAULT') ?? false;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { type, title, status } = queryForm;
    const params: MemberInvoiceTitlePageQuery = {
      memberId: props.memberId,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (type) params.type = type;
    if (title) params.title = title;
    if (status) params.status = status;
    const pageData = await getMemberInvoiceTitlePageApi(params);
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
  queryForm.type = undefined;
  queryForm.title = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 5;
  loadData();
}

function openDetail(row: MemberInvoiceTitleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MemberInvoiceTitleDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

watch(
  () => props.memberId,
  () => {
    pager.current = 1;
    loadData();
  },
  { immediate: true },
);

getMemberInvoiceTitleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberInvoiceTitleStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <div>
    <div class="mb-3 flex flex-wrap items-center justify-between gap-3">
      <Form class="flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="抬头类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-32"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="抬头名称" name="title">
          <Input
            v-model:value="queryForm.title"
            allow-clear
            class="w-40"
            placeholder="请输入抬头名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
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
      <Button type="primary" @click="openCreate">新增发票抬头</Button>
    </div>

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
      :scroll="{ x: 940 }"
      row-key="id"
      size="small"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          <Tag :color="record.type === 'COMPANY' ? 'blue' : 'default'">
            {{ typeText(record.type) }}
          </Tag>
        </template>
        <template v-if="column.key === 'features'">
          <Tag v-if="isDefault(record as MemberInvoiceTitleDTO)" color="gold">默认</Tag>
          <span v-else>-</span>
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
            {{ statusText(record.status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime(record.createTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Space size="small">
            <Button size="small" type="link" @click="openDetail(record as MemberInvoiceTitleDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openEdit(record as MemberInvoiceTitleDTO)">
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <Drawer v-model:open="detailOpen" placement="right" title="发票抬头详情" width="480px">
      <MemberInvoiceTitleDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增发票抬头' : '修改发票抬头'"
      width="480px"
    >
      <MemberInvoiceTitleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :member-id="memberId"
        @success="
          () => {
            upsertOpen = false;
            loadData();
          }
        "
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
