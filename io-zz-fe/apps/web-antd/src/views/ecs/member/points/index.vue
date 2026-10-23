<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  MemberAccountDTO,
  MemberAccountTransDirection,
  MemberAccountTransDTO,
  MemberAccountTransPageQuery,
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
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getMemberAccountListApi,
  getMemberAccountTransDirectionOptions,
  getMemberAccountTransPageApi,
  getMemberListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import MemberSelect from '../components/member-select.vue';
import MemberAccountTransDetail from './detail.vue';

const route = useRoute();

/** 查询表单 */
const queryForm = reactive<{
  bizNo?: string;
  direction?: MemberAccountTransDirection;
  memberId?: number;
  transNo?: string;
}>({
  memberId: undefined,
  direction: undefined,
  transNo: undefined,
  bizNo: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
/** 积分账户流水（已按积分账户过滤） */
const records = ref<MemberAccountTransDTO[]>([]);
const total = ref(0);

/** 交易方向选项 */
const directionOptions = ref<WebOption[]>([]);

/** 会员ID → 昵称（列表反查） */
const memberMap = ref<Record<number, string>>({});
/** 账户ID → 账户（列表反查，用于过滤积分账户与展示账户名） */
const accountMap = ref<Record<number, MemberAccountDTO>>({});

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'memberId', key: 'memberId', title: '会员', width: 140 },
  { dataIndex: 'transNo', key: 'transNo', title: '流水号', width: 200 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 120 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 160 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 90 },
  { dataIndex: 'amount', key: 'amount', title: '金额', width: 110 },
  { dataIndex: 'afterAvailable', key: 'afterAvailable', title: '交易后可用', width: 120 },
  { dataIndex: 'afterFrozen', key: 'afterFrozen', title: '交易后冻结', width: 120 },
  { dataIndex: 'afterTotal', key: 'afterTotal', title: '交易后总', width: 120 },
  { dataIndex: 'summary', key: 'summary', title: '摘要', width: 140 },
  { dataIndex: 'transTime', key: 'transTime', title: '交易时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 100 },
];

function directionText(direction?: MemberAccountTransDirection) {
  return (
    directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-'
  );
}

function memberText(memberId?: number) {
  if (memberId === undefined || memberId === null) return '-';
  return memberMap.value[memberId] ?? `会员#${memberId}`;
}

function amountText(amount?: number) {
  return amount === undefined || amount === null ? '-' : String(amount);
}

/** 反查会员昵称与账户信息，并过滤出积分账户流水 */
async function resolveRows(rows: MemberAccountTransDTO[]) {
  const memberIds = [
    ...new Set(rows.map((item) => item.memberId).filter((id): id is number => !!id)),
  ];
  const accountIds = [
    ...new Set(rows.map((item) => item.accountId).filter((id): id is number => !!id)),
  ];
  const [members, accounts] = await Promise.all([
    memberIds.length > 0
      ? getMemberListApi({ ids: memberIds }).catch(() => [] as MemberDTO[])
      : Promise.resolve([] as MemberDTO[]),
    accountIds.length > 0
      ? getMemberAccountListApi({ ids: accountIds }).catch(() => [] as MemberAccountDTO[])
      : Promise.resolve([] as MemberAccountDTO[]),
  ]);
  const memberNames: Record<number, string> = {};
  members.forEach((item) => {
    memberNames[item.id] = item.nickname ?? `会员#${item.id}`;
  });
  const accountsById: Record<number, MemberAccountDTO> = {};
  accounts.forEach((item) => {
    accountsById[item.id] = item;
  });
  memberMap.value = memberNames;
  accountMap.value = accountsById;
  // 只保留积分账户（POINTS）流水，账户信息缺失时无法确认类型，剔除
  return rows.filter((item) => item.accountId && accountsById[item.accountId]?.type === 'POINTS');
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { memberId, direction, transNo, bizNo } = queryForm;
    const params: MemberAccountTransPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (memberId !== undefined) params.memberId = memberId;
    if (direction) params.direction = direction;
    if (transNo) params.transNo = transNo;
    if (bizNo) params.bizNo = bizNo;
    const pageData = await getMemberAccountTransPageApi(params);
    total.value = pageData.total ?? 0;
    records.value = await resolveRows(pageData.records ?? []);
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
  queryForm.direction = undefined;
  queryForm.transNo = undefined;
  queryForm.bizNo = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MemberAccountTransDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

onMounted(() => {
  // 从会员主表「会员数据」跳入时携带 memberId，直接按该会员过滤
  const memberId = Number(route.query.memberId);
  if (Number.isInteger(memberId) && memberId > 0) {
    queryForm.memberId = memberId;
  }
  loadData();
  getMemberAccountTransDirectionOptions().then((options) => {
    directionOptions.value = options;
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
        <Form.Item label="方向" name="direction">
          <Select
            v-model:value="queryForm.direction"
            allow-clear
            class="w-36"
            placeholder="请选择方向"
            :options="directionOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="流水号" name="transNo">
          <Input
            v-model:value="queryForm.transNo"
            allow-clear
            class="w-52"
            placeholder="请输入流水号"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="业务单号" name="bizNo">
          <Input
            v-model:value="queryForm.bizNo"
            allow-clear
            class="w-52"
            placeholder="请输入业务单号"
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
          <template v-if="column.key === 'direction'">
            <Tag :color="record.direction === 'IN' ? 'success' : 'error'">
              {{ directionText(record.direction) }}
            </Tag>
          </template>
          <template v-if="column.key === 'amount'">
            {{ amountText(record.amount) }}
          </template>
          <template v-if="column.key === 'afterAvailable'">
            {{ amountText(record.afterAvailable) }}
          </template>
          <template v-if="column.key === 'afterFrozen'">
            {{ amountText(record.afterFrozen) }}
          </template>
          <template v-if="column.key === 'afterTotal'">
            {{ amountText(record.afterTotal) }}
          </template>
          <template v-if="column.key === 'transTime'">
            {{ formatDateTime(record.transTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as MemberAccountTransDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="积分明细详情" width="560px">
      <MemberAccountTransDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
