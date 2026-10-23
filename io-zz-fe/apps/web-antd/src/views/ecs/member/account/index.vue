<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberAccountDTO,
  MemberAccountPageQuery,
  MemberAccountType,
  MemberDTO,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getMemberAccountPageApi,
  getMemberAccountStatusOptions,
  getMemberAccountTypeOptions,
  getMemberListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import MemberSelect from '../components/member-select.vue';
import MemberAccountDetail from './detail.vue';
import MemberAccountProcess from './process.vue';
import MemberAccountUpsert from './upsert.vue';

const route = useRoute();

/** 查询表单 */
const queryForm = reactive<{
  memberId?: number;
  status?: EnableStatus;
  type?: MemberAccountType;
}>({
  memberId: undefined,
  type: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberAccountDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 会员ID → 昵称（列表反查） */
const memberMap = ref<Record<number, string>>({});

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberAccountUpsert>>();

/** 交易抽屉 */
const processOpen = ref(false);
const processAccount = ref<MemberAccountDTO>();
const processRef = ref<InstanceType<typeof MemberAccountProcess>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'memberId', key: 'memberId', title: '会员', width: 140 },
  { dataIndex: 'type', key: 'type', title: '账户类型', width: 120 },
  { dataIndex: 'name', key: 'name', title: '账户名称', width: 140 },
  { dataIndex: 'totalAmount', key: 'totalAmount', title: '总金额', width: 120 },
  { dataIndex: 'frozenAmount', key: 'frozenAmount', title: '冻结金额', width: 120 },
  { dataIndex: 'availableAmount', key: 'availableAmount', title: '可用金额', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 200 },
];

function typeText(type?: MemberAccountType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function memberText(memberId?: number) {
  if (memberId === undefined || memberId === null) return '-';
  return memberMap.value[memberId] ?? `会员#${memberId}`;
}

function amountText(amount?: number) {
  return amount === undefined || amount === null ? '-' : String(amount);
}

/** 加载列表后反查会员昵称 */
async function loadMemberNames(rows: MemberAccountDTO[]) {
  const ids = [...new Set(rows.map((item) => item.memberId).filter((id): id is number => !!id))];
  if (ids.length === 0) return;
  try {
    const members: MemberDTO[] = await getMemberListApi({ ids });
    const map: Record<number, string> = {};
    members.forEach((item) => {
      map[item.id] = item.nickname ?? `会员#${item.id}`;
    });
    memberMap.value = map;
  } catch {
    // 反查失败不阻塞列表展示
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { memberId, type, status } = queryForm;
    const params: MemberAccountPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (memberId !== undefined) params.memberId = memberId;
    if (type) params.type = type;
    if (status) params.status = status;
    const pageData = await getMemberAccountPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
    await loadMemberNames(records.value);
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.memberId = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MemberAccountDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MemberAccountDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openProcess(row: MemberAccountDTO) {
  processAccount.value = row;
  processOpen.value = true;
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

function handleProcessSuccess() {
  processOpen.value = false;
  loadData();
}

/** 底栏交易：校验与提交由表单组件内部完成 */
async function handleProcessSave() {
  await processRef.value?.submit();
}

onMounted(() => {
  // 从会员主表「会员数据」跳入时携带 memberId，直接按该会员过滤
  const memberId = Number(route.query.memberId);
  if (Number.isInteger(memberId) && memberId > 0) {
    queryForm.memberId = memberId;
  }
  loadData();
  getMemberAccountTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getMemberAccountStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="会员" name="memberId">
          <MemberSelect v-model:value="queryForm.memberId" class="w-64" />
        </Form.Item>
        <Form.Item label="账户类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增账户</Button>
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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'memberId'">
            {{ memberText(record.memberId) }}
          </template>
          <template v-if="column.key === 'type'">
            <Tag :color="record.type === 'POINTS' ? 'gold' : 'green'">
              {{ typeText(record.type) }}
            </Tag>
          </template>
          <template v-if="column.key === 'totalAmount'">
            {{ amountText(record.totalAmount) }}
          </template>
          <template v-if="column.key === 'frozenAmount'">
            {{ amountText(record.frozenAmount) }}
          </template>
          <template v-if="column.key === 'availableAmount'">
            {{ amountText(record.availableAmount) }}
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
              <Button size="small" type="link" @click="openEdit(record as MemberAccountDTO)">
                修改
              </Button>
              <Button size="small" type="link" @click="openProcess(record as MemberAccountDTO)">
                交易
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="账户详情" width="560px">
      <MemberAccountDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增账户' : '修改账户'"
      width="480px"
    >
      <MemberAccountUpsert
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

    <Drawer
      v-model:open="processOpen"
      placement="right"
      title="账户交易"
      width="480px"
    >
      <MemberAccountProcess
        v-if="processOpen"
        ref="processRef"
        :account="processAccount"
        @success="handleProcessSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="processOpen = false">取消</Button>
          <Button type="primary" @click="handleProcessSave">交易</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
