<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberAccountDTO,
  MemberAccountPageQuery,
  MemberAccountType,
  WebOption,
} from '#/api/member';

import { reactive, ref, watch } from 'vue';

import { Button, Drawer, Form, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  formatMemberAccountAmount,
  getMemberAccountPageApi,
  getMemberAccountStatusOptions,
  getMemberAccountTypeOptions,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

import MemberAccountDetail from '../../account/detail.vue';
import MemberAccountProcess from '../../account/process.vue';

const props = defineProps<{
  /** 会员ID（详情内嵌 Tab，会员固定） */
  memberId: number;
}>();

/** 查询表单（会员固定，仅类型/状态可筛） */
const queryForm = reactive<{
  status?: EnableStatus;
  type?: MemberAccountType;
}>({
  type: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 5 });

const loading = ref(false);
const records = ref<MemberAccountDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 交易抽屉 */
const processOpen = ref(false);
const processAccount = ref<MemberAccountDTO>();
const processRef = ref<InstanceType<typeof MemberAccountProcess>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'type', key: 'type', title: '账户类型', width: 110 },
  { dataIndex: 'name', key: 'name', title: '账户名称', width: 130 },
  { dataIndex: 'totalAmount', key: 'totalAmount', title: '总金额', width: 120 },
  { dataIndex: 'frozenAmount', key: 'frozenAmount', title: '冻结金额', width: 120 },
  { dataIndex: 'availableAmount', key: 'availableAmount', title: '可用金额', width: 120 },
  { dataIndex: 'cumulativeAmount', key: 'cumulativeAmount', title: '累计入账', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 160 },
];

function typeText(type?: MemberAccountType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 金额展示按账户类型拼接单位（BALANCE-元 / POINTS-个） */
function amountText(amount?: number, type?: MemberAccountType) {
  return formatMemberAccountAmount(amount, type);
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { type, status } = queryForm;
    const params: MemberAccountPageQuery = {
      memberId: props.memberId,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (type) params.type = type;
    if (status) params.status = status;
    const pageData = await getMemberAccountPageApi(params);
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
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 5;
  loadData();
}

function openDetail(row: MemberAccountDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openProcess(row: MemberAccountDTO) {
  processAccount.value = row;
  processOpen.value = true;
}

/** 底栏交易：校验与提交由表单组件内部完成 */
async function handleProcessSave() {
  await processRef.value?.submit();
}

watch(
  () => props.memberId,
  () => {
    pager.current = 1;
    loadData();
  },
  { immediate: true },
);

getMemberAccountTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberAccountStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <div>
    <Form class="mb-3 flex flex-wrap gap-3" layout="inline" :model="queryForm">
      <Form.Item label="账户类型" name="type">
        <Select
          v-model:value="queryForm.type"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      :scroll="{ x: 980 }"
      row-key="id"
      size="small"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          <Tag :color="record.type === 'POINTS' ? 'gold' : 'green'">
            {{ typeText(record.type) }}
          </Tag>
        </template>
        <template v-if="column.key === 'totalAmount'">
          {{ amountText(record.totalAmount, record.type) }}
        </template>
        <template v-if="column.key === 'frozenAmount'">
          {{ amountText(record.frozenAmount, record.type) }}
        </template>
        <template v-if="column.key === 'availableAmount'">
          {{ amountText(record.availableAmount, record.type) }}
        </template>
        <template v-if="column.key === 'cumulativeAmount'">
          {{ amountText(record.cumulativeAmount, record.type) }}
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
            <Button size="small" type="link" @click="openDetail(record as MemberAccountDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openProcess(record as MemberAccountDTO)">
              交易
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <Drawer v-model:open="detailOpen" placement="right" title="账户详情" width="860px">
      <MemberAccountDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer v-model:open="processOpen" placement="right" title="账户交易" width="480px">
      <MemberAccountProcess
        v-if="processOpen"
        ref="processRef"
        :account="processAccount"
        @success="
          () => {
            processOpen = false;
            loadData();
          }
        "
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="processOpen = false">取消</Button>
          <Button type="primary" @click="handleProcessSave">交易</Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
