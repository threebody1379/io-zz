<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  McpServerDTO,
  McpServerHealth,
  McpServerPageQuery,
  McpServerType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, message, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMcpServerHealthOptions,
  getMcpServerPageApi,
  getMcpServerTypeOptions,
  refreshMcpServerToolApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import McpToolPanel from '../tool/index.vue';
import McpServerDetail from './detail.vue';
import McpServerUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  healthStatus?: McpServerHealth;
  nameLike?: string;
  status?: EnableStatus;
  type?: McpServerType;
}>({
  nameLike: undefined,
  code: undefined,
  type: undefined,
  status: undefined,
  healthStatus: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<McpServerDTO[]>([]);
const total = ref(0);

const typeOptions = ref<WebOption[]>([]);
const healthOptions = ref<WebOption[]>([]);

/** 查看 Tools 抽屉 */
const toolsOpen = ref(false);
const toolsServerId = ref<number>();
const toolsServerName = ref('');

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

const upsertOpen = ref(false);
const upsertId = ref<number>();

function typeText(type?: McpServerType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function healthText(status?: McpServerHealth) {
  return healthOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusText(status?: EnableStatus) {
  return status === 'ENABLE' ? '启用' : status === 'DISABLE' ? '禁用' : '-';
}

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '服务器名称', width: 180, ellipsis: true },
  { dataIndex: 'code', key: 'code', title: '编码', width: 140, ellipsis: true },
  { dataIndex: 'type', key: 'type', title: '连接类型', width: 140 },
  { dataIndex: 'url', key: 'url', title: '远程地址', width: 220, ellipsis: true },
  { dataIndex: 'healthStatus', key: 'healthStatus', title: '健康状态', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 220,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, code, type, status, healthStatus } = queryForm;
    const params: McpServerPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (code) {
      params.code = code;
    }
    if (type) {
      params.type = type;
    }
    if (status) {
      params.status = status;
    }
    if (healthStatus) {
      params.healthStatus = healthStatus;
    }
    const pageData = await getMcpServerPageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.code = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  queryForm.healthStatus = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: McpServerDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: McpServerDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 打开查看 Tools 抽屉 */
function openTools(row: McpServerDTO) {
  toolsServerId.value = row.id;
  toolsServerName.value = row.name ?? row.code ?? '';
  toolsOpen.value = true;
}

/** 同步 Tools：调用后端 /agent/mcp-server/tool/refresh */
const syncingId = ref<number>();
async function handleSyncTools(row: McpServerDTO) {
  if (row.id === undefined) {
    return;
  }
  syncingId.value = row.id;
  try {
    await refreshMcpServerToolApi(row.id);
    message.success('同步 Tool 成功');
    loadData();
  } catch {
    message.error('同步 Tool 失败');
  } finally {
    syncingId.value = undefined;
  }
}

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof McpServerUpsert>>();

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  getMcpServerTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getMcpServerHealthOptions().then((options) => {
    healthOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="服务器名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="服务器编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="连接类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="连接类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item label="健康状态" name="healthStatus">
          <Select
            v-model:value="queryForm.healthStatus"
            allow-clear
            class="w-32"
            placeholder="健康状态"
            :options="healthOptions.map((item) => ({ label: item.name, value: item.code }))"
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="状态"
            :options="[
              { label: '启用', value: 'ENABLE' },
              { label: '禁用', value: 'DISABLE' },
            ]"
            @change="handleSearch"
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
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增 MCP Server</Button>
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
        :scroll="{ x: 1250 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText((record as McpServerDTO).type) }}
          </template>
          <template v-if="column.key === 'url'">
            <span :title="(record as McpServerDTO).url || '-'">
              {{ (record as McpServerDTO).url || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'healthStatus'">
            <Tag
              :color="
                (record as McpServerDTO).healthStatus === 'ONLINE'
                  ? 'success'
                  : (record as McpServerDTO).healthStatus === 'OFFLINE'
                    ? 'error'
                    : 'default'
              "
            >
              {{ healthText((record as McpServerDTO).healthStatus) }}
            </Tag>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as McpServerDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as McpServerDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as McpServerDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as McpServerDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as McpServerDTO)">修改</Menu.Item>
                    <Menu.Item key="tools" @click="openTools(record as McpServerDTO)">
                      查看 Tools
                    </Menu.Item>
                    <Menu.Item key="sync" @click="handleSyncTools(record as McpServerDTO)">
                      同步 Tool
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="MCP Server 详情" width="720px">
      <McpServerDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增 MCP Server' : '修改 MCP Server'"
      width="560px"
    >
      <McpServerUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 查看 Tools（侧边栏） -->
    <Drawer
      v-model:open="toolsOpen"
      placement="right"
      :title="`Tools · ${toolsServerName}`"
      width="920px"
    >
      <McpToolPanel v-if="toolsOpen" :mcp-server-id="toolsServerId" embedded />
      <template #footer>
        <Space>
          <Button @click="toolsOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
