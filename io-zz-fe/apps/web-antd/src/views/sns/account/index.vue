<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  SnsAccountDTO,
  SnsAccountPageQuery,
  SnsAccountPlatform,
  SnsAccountType,
  SnsAccountTypeOption,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getSnsAccountPageApi,
  getSnsAccountPlatformOptions,
  getSnsAccountStatusOptions,
  getSnsAccountTypeOptions,
  getSnsAccountTypesByPlatform,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import SnsAccountDetail from './detail.vue';
import SnsAccountUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  accountType?: SnsAccountType;
  keyword?: string;
  platform?: SnsAccountPlatform;
  status?: EnableStatus;
}>({
  platform: undefined,
  accountType: undefined,
  status: undefined,
  keyword: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<SnsAccountDTO[]>([]);
const total = ref(0);

const platformOptions = ref<WebOption[]>([]);
const accountTypeOptions = ref<SnsAccountTypeOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 当前平台下可选的账号类型 */
const filteredAccountTypeOptions = computed(() =>
  getSnsAccountTypesByPlatform(queryForm.platform, accountTypeOptions.value),
);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof SnsAccountUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'platform', key: 'platform', title: '平台', width: 110 },
  { dataIndex: 'accountType', key: 'accountType', title: '账号类型', width: 150 },
  { dataIndex: 'platformAccountId', key: 'platformAccountId', title: '平台账号ID', minWidth: 180 },
  { dataIndex: 'nickname', key: 'nickname', title: '账号昵称', minWidth: 150 },
  { dataIndex: 'appId', key: 'appId', title: 'AppID', minWidth: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 140 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function handlePlatformChange() {
  queryForm.accountType = undefined;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: SnsAccountPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (queryForm.platform) params.platform = queryForm.platform;
    if (queryForm.accountType) params.accountType = queryForm.accountType;
    if (queryForm.status) params.status = queryForm.status;
    if (queryForm.keyword?.trim()) params.keyword = queryForm.keyword.trim();
    const pageData = await getSnsAccountPageApi(params);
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
  queryForm.platform = undefined;
  queryForm.accountType = undefined;
  queryForm.status = undefined;
  queryForm.keyword = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: SnsAccountDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: SnsAccountDTO) {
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
  getSnsAccountPlatformOptions().then((options) => {
    platformOptions.value = options;
  });
  getSnsAccountTypeOptions().then((options) => {
    accountTypeOptions.value = options;
  });
  getSnsAccountStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">凭证加密存储，密钥仅以打码形式展示</span>
      </template>
      <Form.Item label="平台" name="platform">
        <Select
          v-model:value="queryForm.platform"
          allow-clear
          class="w-36"
          placeholder="请选择平台"
          :options="platformOptions.map((item) => ({ label: item.name, value: item.code }))"
          @change="handlePlatformChange"
        />
      </Form.Item>
      <Form.Item label="账号类型" name="accountType">
        <Select
          v-model:value="queryForm.accountType"
          allow-clear
          class="w-40"
          placeholder="请选择账号类型"
          :options="filteredAccountTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      <Form.Item label="关键字" name="keyword">
        <Input
          v-model:value="queryForm.keyword"
          allow-clear
          class="w-48"
          placeholder="昵称 / 平台账号ID / AppID"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增账号</Button>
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
          <template v-if="column.key === 'platform'">
            {{ optionText(platformOptions, record.platform) }}
          </template>
          <template v-if="column.key === 'accountType'">
            {{ optionText(accountTypeOptions, record.accountType) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as SnsAccountDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as SnsAccountDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="SNS 账号详情" width="560px">
      <SnsAccountDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增SNS账号' : '修改SNS账号'"
      width="520px"
    >
      <SnsAccountUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
