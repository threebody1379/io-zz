<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AppLoginType,
  AccountSessionDTO,
  AccountSessionPageQuery,
  AccountSessionStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getAccountSessionLoginOsOptions,
  getAccountSessionLoginTypeOptions,
  getAccountSessionPageApi,
  getAccountSessionStatusOptions,
  upsertAccountSessionApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import AccountSessionDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  appNameLike?: string;
  loginType?: AppLoginType;
  status?: AccountSessionStatus;
  accountNameLike?: string;
}>({
  appNameLike: undefined,
  loginType: undefined,
  status: undefined,
  accountNameLike: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<AccountSessionDTO[]>([]);
const total = ref(0);

/** 字典下拉选项（web-options，接口不可用时有内置兜底） */
const statusOptions = ref<WebOption[]>([]);
const loginTypeOptions = ref<WebOption[]>([]);
const loginOsOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailVisible = ref(false);
const detailId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'accountName', key: 'accountName', title: '用户名', width: 120 },
  { dataIndex: 'appName', key: 'appName', title: '应用名称', minWidth: 140 },
  { dataIndex: 'loginType', key: 'loginType', title: '登录方式', width: 140 },
  { dataIndex: 'loginOs', key: 'loginOs', title: '登录平台', width: 120 },
  { dataIndex: 'loginIp', key: 'loginIp', title: '登录IP', width: 150 },
  { dataIndex: 'loginTime', key: 'loginTime', title: '登录时间', width: 180 },
  { dataIndex: 'logoutTime', key: 'logoutTime', title: '退出时间', width: 180 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 160,
  },
];

/** 枚举 code → 字典中文文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 加载会话（登录日志）列表 */
async function loadData() {
  loading.value = true;
  try {
    const { appNameLike, loginType, status, accountNameLike } = queryForm;
    // iam-server 空字符串会触发参数校验失败，仅传有值字段；
    // 用户名/应用名称模糊匹配传 accountNameLike/appNameLike（LIKE）
    const params: AccountSessionPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (appNameLike) {
      params.appNameLike = appNameLike;
    }
    if (accountNameLike) {
      params.accountNameLike = accountNameLike;
    }
    if (loginType) {
      params.loginType = loginType;
    }
    if (status) {
      params.status = status;
    }

    const pageData = await getAccountSessionPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** 查询 */
function handleSearch() {
  pager.current = 1;
  loadData();
}

/** 重置 */
function handleReset() {
  queryForm.appNameLike = undefined;
  queryForm.accountNameLike = undefined;
  queryForm.loginType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: AccountSessionDTO) {
  detailId.value = row.id;
  detailVisible.value = true;
}

/** 强制下线（走 /account-session/upsert，将状态更新为 LOGGED_OUT） */
function handleLogout(row: AccountSessionDTO) {
  Modal.confirm({
    content: `确定要将用户【${row.accountName ?? '-'}】的会话下线吗？下线后该会话将立即失效，需重新登录。`,
    okButtonProps: { danger: true },
    okText: '下线',
    title: '确认下线',
    async onOk() {
      try {
        await upsertAccountSessionApi({ id: row.id, status: 'LOGGED_OUT' });
        message.success('已下线');
        await loadData();
      } catch {
        // 错误提示由 request 拦截器统一处理
      }
    },
  });
}

onMounted(() => {
  loadData();
  // 字典走 web-options 缓存（同一路径全局仅请求一次），内部含内置兜底，不会抛错
  getAccountSessionStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getAccountSessionLoginTypeOptions().then((options) => {
    loginTypeOptions.value = options;
  });
  getAccountSessionLoginOsOptions().then((options) => {
    loginOsOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="用户名" name="accountNameLike">
        <Input
          v-model:value="queryForm.accountNameLike"
          allow-clear
          class="w-48"
          placeholder="请输入用户名"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="应用名称" name="appNameLike">
        <Input
          v-model:value="queryForm.appNameLike"
          allow-clear
          class="w-48"
          placeholder="请输入应用名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="登录方式" name="loginType">
        <Select
          v-model:value="queryForm.loginType"
          allow-clear
          class="w-44"
          placeholder="请选择登录方式"
          :options="loginTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
    </QueryCard>

    <TableCard>
      <!-- 数据表格 -->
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
        :scroll="{ x: 1300 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'loginType'">
            {{ optionText(loginTypeOptions, record.loginType) }}
          </template>
          <template v-if="column.key === 'loginOs'">
            {{ optionText(loginOsOptions, record.loginOs) }}
          </template>
          <template v-if="column.key === 'loginTime'">
            {{ formatDateTime(record.loginTime) }}
          </template>
          <template v-if="column.key === 'logoutTime'">
            {{ formatDateTime(record.logoutTime) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'LOGGED_IN' ? 'success' : 'default'">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as AccountSessionDTO)"
              >
                详情
              </Button>
              <Button
                v-if="record.status === 'LOGGED_IN'"
                danger
                size="small"
                type="link"
                @click="handleLogout(record as AccountSessionDTO)"
              >
                下线
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailVisible"
      placement="right"
      title="登录日志详情"
      width="560px"
    >
      <AccountSessionDetail :id="detailId" />
      <template #footer>
        <Button @click="detailVisible = false">关闭</Button>
      </template>
    </Drawer>
  </Page>
</template>
