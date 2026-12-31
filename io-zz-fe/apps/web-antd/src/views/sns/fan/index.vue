<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SnsAccountDTO,
  SnsFanDTO,
  SnsFanPageQuery,
  SnsFanPlatform,
  SnsFanStatus,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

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
  getSnsAccountListApi,
  getSnsFanPageApi,
  getSnsFanPlatformOptions,
  SNS_FAN_STATUS_OPTIONS,
  syncSnsFansApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import SnsFanDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  accountId?: number;
  nicknameLike?: string;
  platform?: SnsFanPlatform;
  status?: SnsFanStatus;
}>({
  accountId: undefined,
  platform: undefined,
  status: undefined,
  nicknameLike: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const syncing = ref(false);
const records = ref<SnsFanDTO[]>([]);
const total = ref(0);

const platformOptions = ref<WebOption[]>([]);
const accountOptions = ref<SnsAccountDTO[]>([]);

const accountMap = computed(() =>
  new Map(accountOptions.value.map((item) => [item.id, item])),
);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'platform', key: 'platform', title: '平台', width: 110 },
  { dataIndex: 'accountId', key: 'accountId', title: '所属账号', minWidth: 160 },
  { dataIndex: 'platformFanId', key: 'platformFanId', title: '平台粉丝ID', minWidth: 180 },
  { dataIndex: 'unionId', key: 'unionId', title: 'UnionID', minWidth: 160 },
  { dataIndex: 'nickname', key: 'nickname', title: '昵称', minWidth: 140 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'followTime', key: 'followTime', title: '关注时间', width: 180 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function accountText(id?: number) {
  if (id === undefined) return '-';
  const account = accountMap.value.get(id);
  return account ? (account.nickname || account.platformAccountId || String(account.id)) : String(id);
}

/** 加载列表（只传有值字段，带 accountId 收口） */
async function loadData() {
  loading.value = true;
  try {
    const params: SnsFanPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (queryForm.accountId) params.accountId = queryForm.accountId;
    if (queryForm.platform) params.platform = queryForm.platform;
    if (queryForm.status) params.status = queryForm.status;
    if (queryForm.nicknameLike?.trim()) params.nicknameLike = queryForm.nicknameLike.trim();
    const pageData = await getSnsFanPageApi(params);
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
  queryForm.accountId = undefined;
  queryForm.platform = undefined;
  queryForm.status = undefined;
  queryForm.nicknameLike = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 同步一页粉丝：必须先选账号，操作人由后端登录上下文注入 */
async function handleSync() {
  if (!queryForm.accountId) {
    message.warning('请先选择要同步的账号');
    return;
  }
  syncing.value = true;
  try {
    const result = await syncSnsFansApi({ accountId: queryForm.accountId });
    message.success(`本次拉取 ${result.fetched ?? 0} 条，新增 ${result.inserted ?? 0} 条`);
    loadData();
  } finally {
    syncing.value = false;
  }
}

function openDetail(row: SnsFanDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

onMounted(() => {
  loadData();
  getSnsFanPlatformOptions().then((options) => {
    platformOptions.value = options;
  });
  getSnsAccountListApi({ limitSize: 200 }).then((list) => {
    accountOptions.value = list ?? [];
  });
});
</script>

<template>
  <Page content-class="!px-3 !py-4 sm:!px-4">
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">粉丝数据仅由平台同步产生，关注 / 取关状态由平台事件维护</span>
      </template>
      <Form.Item label="所属账号" name="accountId">
        <Select
          v-model:value="queryForm.accountId"
          allow-clear
          class="w-full sm:w-48"
          placeholder="请选择账号"
          :options="accountOptions.map((item) => ({ label: item.nickname || item.platformAccountId, value: item.id }))"
        />
      </Form.Item>
      <Form.Item label="平台" name="platform">
        <Select
          v-model:value="queryForm.platform"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择平台"
          :options="platformOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-full sm:w-32"
          placeholder="请选择状态"
          :options="SNS_FAN_STATUS_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="昵称" name="nicknameLike">
        <Input
          v-model:value="queryForm.nicknameLike"
          allow-clear
          class="w-full sm:w-40"
          placeholder="昵称模糊匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button :loading="syncing" type="primary" @click="handleSync">同步粉丝</Button>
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
        :scroll="{ x: 'max-content' }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'platform'">
            {{ optionText(platformOptions, record.platform) }}
          </template>
          <template v-if="column.key === 'accountId'">
            {{ accountText(record.accountId) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'FOLLOWED' ? 'success' : 'error'">
              {{ SNS_FAN_STATUS_OPTIONS.find((item) => item.code === record.status)?.name ?? record.status }}
            </Tag>
          </template>
          <template v-if="column.key === 'followTime' || column.key === 'createTime'">
            {{ formatDateTime(record[column.key as 'followTime' | 'createTime']) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as SnsFanDTO)">详情</Button>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="粉丝详情" width="min(520px, 100vw)">
      <SnsFanDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>

<style scoped>
@media (max-width: 639px) {
  :deep(.query-fields .ant-form-item) {
    flex: 1 1 100%;
  }
}
</style>
