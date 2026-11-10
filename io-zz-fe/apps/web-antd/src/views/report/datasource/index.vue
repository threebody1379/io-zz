<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  ReportDataSourceDTO,
  ReportDataSourcePageQuery,
  ReportDataSourceType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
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
  getReportDataSourcePageApi,
  getReportDataSourceWebOptionsApi,
  testReportDataSourceApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import DataSourceUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  type?: ReportDataSourceType;
}>({
  code: undefined,
  nameLike: undefined,
  type: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<ReportDataSourceDTO[]>([]);
const total = ref(0);

/** 类型/状态字典（web-options） */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 连接测试中的行 ID */
const testingId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的数据源 ID，undefined 表示新增 */
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof DataSourceUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '数据源编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '数据源名称', minWidth: 180 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'connection', key: 'connection', title: '连接地址', minWidth: 260 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'modifier', key: 'modifier', title: '修改人', width: 110 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 150,
  },
];

function typeText(type?: ReportDataSourceType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 列表连接地址：优先完整 JDBC URL，否则用主机/端口/库名拼接 */
function connectionText(row: ReportDataSourceDTO) {
  if (row.jdbcUrl) {
    return row.jdbcUrl;
  }
  if (row.host) {
    return `${row.host}${row.port ? `:${row.port}` : ''}${
      row.databaseName ? `/${row.databaseName}` : ''
    }`;
  }
  return '-';
}

async function loadOptions() {
  const options = await getReportDataSourceWebOptionsApi();
  typeOptions.value = options.types ?? [];
  statusOptions.value = options.statuses ?? [];
}

async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, type, status } = queryForm;
    // 空串会被当成查询条件，仅传有值字段
    const params: ReportDataSourcePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (type) {
      params.type = type;
    }
    if (status) {
      params.status = status;
    }

    const pageData = await getReportDataSourcePageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 已保存数据源直接用后端保存的配置测试连接 */
async function handleTest(row: ReportDataSourceDTO) {
  testingId.value = row.id;
  try {
    const result = await testReportDataSourceApi({ id: row.id });
    if (result.success) {
      message.success(
        `连接成功（${result.elapsedMillis ?? 0} ms，${
          result.productName ?? '未知数据库'
        }）`,
      );
    } else {
      message.error(`连接失败：${result.message ?? '未知错误'}`);
    }
  } finally {
    testingId.value = undefined;
  }
}

/** 新增数据源：空表单打开抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 编辑数据源：按 id 回填后打开抽屉 */
function openEdit(row: ReportDataSourceDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadOptions();
  loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="数据源编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="请选择类型"
            :options="
              typeOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头新增 -->
      <div class="mb-3 flex items-center justify-between border-t border-muted pt-3">
        <span class="text-xs text-muted-foreground">
          报表设计器与报表执行均通过此处维护的 JDBC 数据源取数；保存后可测试连通性
        </span>
        <Button type="primary" @click="openCreate">新增数据源</Button>
      </div>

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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText((record as ReportDataSourceDTO).type) }}
          </template>
          <template v-if="column.key === 'connection'">
            <span :title="connectionText(record as ReportDataSourceDTO)">
              {{ connectionText(record as ReportDataSourceDTO) }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as ReportDataSourceDTO).status === 'ENABLE'
                  ? 'success'
                  : 'error'
              "
            >
              {{ statusText((record as ReportDataSourceDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as ReportDataSourceDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as ReportDataSourceDTO)"
              >
                编辑
              </Button>
              <Button
                size="small"
                type="link"
                :loading="testingId === (record as ReportDataSourceDTO).id"
                @click="handleTest(record as ReportDataSourceDTO)"
              >
                测试连接
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 新增/修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增数据源' : '编辑数据源'"
      width="720px"
    >
      <DataSourceUpsert
        v-if="upsertOpen"
        :id="upsertId"
        ref="upsertRef"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">
            取消
          </Button>
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
