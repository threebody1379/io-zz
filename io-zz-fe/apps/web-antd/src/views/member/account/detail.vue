<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberAccountDTO,
  MemberAccountFreezeDTO,
  MemberAccountFreezeStatus,
  MemberAccountTransDirection,
  MemberAccountTransDTO,
  MemberAccountType,
  WebOption,
} from '#/api/member';

import { reactive, ref, watch } from 'vue';

import {
  Button,
  Form,
  Input,
  message,
  Select,
  Space,
  Spin,
  Table,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';

import {
  formatMemberAccountAmount,
  getMemberAccountDetailApi,
  getMemberAccountFreezePageApi,
  getMemberAccountFreezeStatusOptions,
  getMemberAccountStatusOptions,
  getMemberAccountTransDirectionOptions,
  getMemberAccountTransPageApi,
  getMemberAccountTypeOptions,
  getMemberListApi,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberAccountDTO | null>(null);
const loading = ref(false);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const directionOptions = ref<WebOption[]>([]);
const freezeStatusOptions = ref<WebOption[]>([]);

/** 会员ID → 昵称 */
const memberMap = ref<Record<number, string>>({});

/** 记录 Tab：交易记录 / 冻结记录 */
const recordTab = ref<'freeze' | 'trans'>('trans');

/** 交易记录查询表单（账户固定，仅方向/单号/业务类型可筛） */
const transQueryForm = reactive<{
  bizNo?: string;
  bizType?: string;
  direction?: MemberAccountTransDirection;
  transNo?: string;
}>({
  direction: undefined,
  transNo: undefined,
  bizNo: undefined,
  bizType: undefined,
});

/** 交易记录分页状态（手动维护） */
const transPager = reactive({ current: 1, pageSize: 5 });
const transRecords = ref<MemberAccountTransDTO[]>([]);
const transTotal = ref(0);
const transLoading = ref(false);

/** 冻结记录查询表单（账户固定，仅状态/单号/业务类型可筛） */
const freezeQueryForm = reactive<{
  bizNo?: string;
  bizType?: string;
  freezeNo?: string;
  status?: MemberAccountFreezeStatus;
}>({
  status: undefined,
  freezeNo: undefined,
  bizNo: undefined,
  bizType: undefined,
});

/** 冻结记录分页状态（手动维护） */
const freezePager = reactive({ current: 1, pageSize: 5 });
const freezeRecords = ref<MemberAccountFreezeDTO[]>([]);
const freezeTotal = ref(0);
const freezeLoading = ref(false);

const transColumns: TableColumnsType = [
  { dataIndex: 'transNo', key: 'transNo', title: '流水号', width: 190 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 80 },
  { dataIndex: 'amount', key: 'amount', title: '金额', width: 110 },
  { dataIndex: 'afterSnapshot', key: 'afterAvailable', title: '交易后可用', width: 120 },
  { dataIndex: 'afterSnapshot', key: 'afterTotal', title: '交易后总', width: 120 },
  { dataIndex: 'summary', key: 'summary', title: '摘要', width: 140 },
  { dataIndex: 'transTime', key: 'transTime', title: '交易时间', width: 170 },
];

const freezeColumns: TableColumnsType = [
  { dataIndex: 'freezeNo', key: 'freezeNo', title: '冻结单号', width: 190 },
  { dataIndex: 'transNo', key: 'transNo', title: '关联流水号', width: 190 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150 },
  { dataIndex: 'amount', key: 'amount', title: '金额', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'summary', key: 'summary', title: '摘要', width: 140 },
  { dataIndex: 'transTime', key: 'transTime', title: '操作时间', width: 170 },
];

function typeText(type?: MemberAccountType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function directionText(direction?: MemberAccountTransDirection) {
  return (
    directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-'
  );
}

function freezeStatusText(status?: MemberAccountFreezeStatus) {
  return freezeStatusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 冻结状态标签色：冻结中-金色 / 已完成-绿色 / 已取消-灰色 */
function freezeStatusColor(status?: MemberAccountFreezeStatus) {
  if (status === 'FREEZING') return 'gold';
  if (status === 'SUCCESS') return 'success';
  return 'default';
}

function memberText(memberId?: number) {
  if (memberId === undefined || memberId === null) return '-';
  return memberMap.value[memberId] ?? `会员#${memberId}`;
}

/** 金额展示按账户类型拼接单位（BALANCE-元 / POINTS-个） */
function amountText(amount?: number) {
  return formatMemberAccountAmount(amount, detailData.value?.type);
}

/** 加载交易记录（按账户 + 查询条件分页） */
async function loadTrans() {
  const accountId = detailData.value?.id;
  if (!accountId) {
    transRecords.value = [];
    transTotal.value = 0;
    return;
  }
  transLoading.value = true;
  try {
    const { direction, transNo, bizNo, bizType } = transQueryForm;
    const pageData = await getMemberAccountTransPageApi({
      accountId,
      page: transPager.current,
      pageSize: transPager.pageSize,
      ...(direction ? { direction } : {}),
      ...(transNo ? { transNo } : {}),
      ...(bizNo ? { bizNo } : {}),
      ...(bizType ? { bizType } : {}),
    });
    transRecords.value = pageData.records ?? [];
    transTotal.value = pageData.total ?? 0;
  } finally {
    transLoading.value = false;
  }
}

/** 加载冻结记录（按账户 + 查询条件分页） */
async function loadFreeze() {
  const accountId = detailData.value?.id;
  if (!accountId) {
    freezeRecords.value = [];
    freezeTotal.value = 0;
    return;
  }
  freezeLoading.value = true;
  try {
    const { status, freezeNo, bizNo, bizType } = freezeQueryForm;
    const pageData = await getMemberAccountFreezePageApi({
      accountId,
      page: freezePager.current,
      pageSize: freezePager.pageSize,
      ...(status ? { status } : {}),
      ...(freezeNo ? { freezeNo } : {}),
      ...(bizNo ? { bizNo } : {}),
      ...(bizType ? { bizType } : {}),
    });
    freezeRecords.value = pageData.records ?? [];
    freezeTotal.value = pageData.total ?? 0;
  } finally {
    freezeLoading.value = false;
  }
}

function handleTransSearch() {
  transPager.current = 1;
  loadTrans();
}

function handleTransReset() {
  transQueryForm.direction = undefined;
  transQueryForm.transNo = undefined;
  transQueryForm.bizNo = undefined;
  transQueryForm.bizType = undefined;
  handleTransSearch();
}

function handleFreezeSearch() {
  freezePager.current = 1;
  loadFreeze();
}

function handleFreezeReset() {
  freezeQueryForm.status = undefined;
  freezeQueryForm.freezeNo = undefined;
  freezeQueryForm.bizNo = undefined;
  freezeQueryForm.bizType = undefined;
  handleFreezeSearch();
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      const detail = await getMemberAccountDetailApi(id);
      detailData.value = detail;
      // 反查会员昵称（失败不阻塞展示）
      if (detail.memberId) {
        try {
          const members = await getMemberListApi({ ids: [detail.memberId] });
          const map: Record<number, string> = {};
          members.forEach((item) => {
            map[item.id] = item.nickname ?? `会员#${item.id}`;
          });
          memberMap.value = map;
        } catch {
          memberMap.value = {};
        }
      }
      // 查询条件与分页重置，记录从第一页开始加载
      handleTransReset();
      handleFreezeReset();
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberAccountTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberAccountStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMemberAccountTransDirectionOptions().then((options) => {
  directionOptions.value = options;
});
getMemberAccountFreezeStatusOptions().then((options) => {
  freezeStatusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">账户信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">会员</div>
          <div class="mt-1 break-all text-sm">{{ memberText(detailData.memberId) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账户类型</div>
          <div class="mt-1">
            <Tag :color="detailData.type === 'POINTS' ? 'gold' : 'green'">
              {{ typeText(detailData.type) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">账户名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">总金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.totalAmount) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">可用金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.availableAmount) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">冻结金额</div>
          <div class="mt-1 break-all text-sm">{{ amountText(detailData.frozenAmount) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">累计入账金额</div>
          <div class="mt-1 break-all text-sm">
            {{ amountText(detailData.cumulativeAmount) }}
            <span class="ml-1 text-xs text-muted-foreground">只增不减</span>
          </div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">系统信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">创建人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">创建时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">修改人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">修改时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <!-- 交易记录 / 冻结记录 -->
    <Tabs v-if="detailData" v-model:active-key="recordTab">
      <!-- 交易记录：账户流水（append-only，只读） -->
      <TabPane key="trans" tab="交易记录">
        <Form class="mb-3 flex flex-wrap gap-3" layout="inline" :model="transQueryForm">
          <Form.Item label="方向" name="direction">
            <Select
              v-model:value="transQueryForm.direction"
              allow-clear
              class="w-32"
              placeholder="请选择方向"
              :options="directionOptions.map((item) => ({ label: item.name, value: item.code }))"
            />
          </Form.Item>
          <Form.Item label="流水号" name="transNo">
            <Input
              v-model:value="transQueryForm.transNo"
              allow-clear
              class="w-44"
              placeholder="请输入流水号"
              @press-enter="handleTransSearch"
            />
          </Form.Item>
          <Form.Item label="业务单号" name="bizNo">
            <Input
              v-model:value="transQueryForm.bizNo"
              allow-clear
              class="w-44"
              placeholder="请输入业务单号"
              @press-enter="handleTransSearch"
            />
          </Form.Item>
          <Form.Item label="业务类型" name="bizType">
            <Input
              v-model:value="transQueryForm.bizType"
              allow-clear
              class="w-36"
              placeholder="请输入业务类型"
              @press-enter="handleTransSearch"
            />
          </Form.Item>
          <Form.Item>
            <Space>
              <Button type="primary" @click="handleTransSearch">查询</Button>
              <Button @click="handleTransReset">重置</Button>
            </Space>
          </Form.Item>
        </Form>

        <Table
          :columns="transColumns"
          :data-source="transRecords"
          :loading="transLoading"
          :pagination="{
            current: transPager.current,
            pageSize: transPager.pageSize,
            showSizeChanger: true,
            showTotal: (t: number) => `共 ${t} 条`,
            total: transTotal,
          }"
          :scroll="{ x: 1180 }"
          row-key="id"
          size="small"
          @change="
            (pagination: { current?: number; pageSize?: number }) => {
              transPager.current = pagination.current ?? 1;
              transPager.pageSize = pagination.pageSize ?? 5;
              loadTrans();
            }
          "
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'direction'">
              <Tag :color="record.direction === 'IN' ? 'success' : 'error'">
                {{ directionText(record.direction) }}
              </Tag>
            </template>
            <template v-if="column.key === 'amount'">
              {{ amountText(record.amount) }}
            </template>
            <template v-if="column.key === 'afterAvailable'">
              {{ amountText(record.afterSnapshot?.available) }}
            </template>
            <template v-if="column.key === 'afterTotal'">
              {{ amountText(record.afterSnapshot?.total) }}
            </template>
            <template v-if="column.key === 'transTime'">
              {{ formatDateTime(record.transTime) }}
            </template>
          </template>
        </Table>
      </TabPane>

      <!-- 冻结记录：冻结 -> 扣减（SUCCESS）/ 取消（CANCELED） -->
      <TabPane key="freeze" tab="冻结记录">
        <Form class="mb-3 flex flex-wrap gap-3" layout="inline" :model="freezeQueryForm">
          <Form.Item label="状态" name="status">
            <Select
              v-model:value="freezeQueryForm.status"
              allow-clear
              class="w-32"
              placeholder="请选择状态"
              :options="freezeStatusOptions.map((item) => ({ label: item.name, value: item.code }))"
            />
          </Form.Item>
          <Form.Item label="冻结单号" name="freezeNo">
            <Input
              v-model:value="freezeQueryForm.freezeNo"
              allow-clear
              class="w-44"
              placeholder="请输入冻结单号"
              @press-enter="handleFreezeSearch"
            />
          </Form.Item>
          <Form.Item label="业务单号" name="bizNo">
            <Input
              v-model:value="freezeQueryForm.bizNo"
              allow-clear
              class="w-44"
              placeholder="请输入业务单号"
              @press-enter="handleFreezeSearch"
            />
          </Form.Item>
          <Form.Item label="业务类型" name="bizType">
            <Input
              v-model:value="freezeQueryForm.bizType"
              allow-clear
              class="w-36"
              placeholder="请输入业务类型"
              @press-enter="handleFreezeSearch"
            />
          </Form.Item>
          <Form.Item>
            <Space>
              <Button type="primary" @click="handleFreezeSearch">查询</Button>
              <Button @click="handleFreezeReset">重置</Button>
            </Space>
          </Form.Item>
        </Form>

        <Table
          :columns="freezeColumns"
          :data-source="freezeRecords"
          :loading="freezeLoading"
          :pagination="{
            current: freezePager.current,
            pageSize: freezePager.pageSize,
            showSizeChanger: true,
            showTotal: (t: number) => `共 ${t} 条`,
            total: freezeTotal,
          }"
          :scroll="{ x: 1160 }"
          row-key="id"
          size="small"
          @change="
            (pagination: { current?: number; pageSize?: number }) => {
              freezePager.current = pagination.current ?? 1;
              freezePager.pageSize = pagination.pageSize ?? 5;
              loadFreeze();
            }
          "
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'amount'">
              {{ amountText(record.amount) }}
            </template>
            <template v-if="column.key === 'status'">
              <Tag :color="freezeStatusColor(record.status)">
                {{ freezeStatusText(record.status) }}
              </Tag>
            </template>
            <template v-if="column.key === 'transTime'">
              {{ formatDateTime(record.transTime) }}
            </template>
          </template>
        </Table>
      </TabPane>
    </Tabs>
  </Spin>
</template>
