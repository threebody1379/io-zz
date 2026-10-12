<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  ToolCallParams,
  ToolDTO,
  ToolJsonSchema,
  ToolPageQuery,
  ToolType,
  ToolUpsertParams,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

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
  callToolApi,
  formatToolSchema,
  getToolPageApi,
  getToolWebOptionsApi,
  toolConfigUrl,
  upsertToolApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import RegisteredDetail from './registered-detail.vue';
import ToolSchemaEditor from './registered-upsert-schema.vue';

const HTTP_METHODS = ['GET', 'POST', 'PUT', 'DELETE', 'PATCH'];

/* ----------------------------- 字典选项 ----------------------------- */
const typeOptions = ref<WebOption[]>([{ code: 'HTTP', name: 'HTTP 调用' }]);
const statusOptions = ref<WebOption[]>([
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
]);

async function loadWebOptions() {
  try {
    const group = await getToolWebOptionsApi();
    if (group.types?.length) {
      typeOptions.value = group.types;
    }
    if (group.statuses?.length) {
      statusOptions.value = group.statuses;
    }
  } catch {
    /* 兜底选项已在默认值中 */
  }
}

/* ----------------------------- 列表 ----------------------------- */
const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<ToolDTO[]>([]);
const total = ref(0);

const queryForm = reactive<{
  nameLike?: string;
  type?: ToolType;
  status?: EnableStatus;
}>({
  nameLike: undefined,
  type: undefined,
  status: undefined,
});

function typeText(type?: ToolType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
}

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function descText(desc?: string) {
  if (!desc) return '-';
  return desc.length > 64 ? `${desc.slice(0, 64)}…` : desc;
}

const columns: TableColumnsType<ToolDTO> = [
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  {
    dataIndex: 'name',
    key: 'name',
    title: '工具名称',
    width: 180,
    ellipsis: true,
  },
  {
    dataIndex: 'description',
    key: 'description',
    title: '描述',
    width: 220,
    ellipsis: true,
  },
  {
    dataIndex: 'config',
    key: 'config',
    title: '请求地址',
    width: 280,
    ellipsis: true,
  },
  {
    dataIndex: 'inputSchema',
    key: 'inputSchema',
    title: '入参 Schema',
    width: 200,
    ellipsis: true,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 180,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const params: ToolPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.nameLike) params.nameLike = queryForm.nameLike;
    if (queryForm.type) params.type = queryForm.type;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getToolPageApi(params);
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
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/* ----------------------------- 新增 / 编辑 ----------------------------- */
const formRef = ref();
const formVisible = ref(false);
const formSaving = ref(false);
const isEdit = ref(false);

const form = reactive({
  id: undefined as number | undefined,
  name: '',
  description: '',
  type: 'HTTP' as ToolType,
  url: '',
  method: 'POST',
  headers: '',
  inputSchema: undefined as ToolJsonSchema | undefined,
  outputSchema: undefined as ToolJsonSchema | undefined,
  status: 'ENABLE' as EnableStatus,
});

const rules = {
  name: [{ required: true, message: '请输入工具名称' }],
  type: [{ required: true, message: '请选择工具类型' }],
  url: [{ required: true, message: '请输入请求地址 url' }],
};

function resetForm() {
  form.id = undefined;
  form.name = '';
  form.description = '';
  form.type = 'HTTP';
  form.url = '';
  form.method = 'POST';
  form.headers = '';
  form.inputSchema = undefined;
  form.outputSchema = undefined;
  form.status = 'ENABLE';
}

async function openCreate() {
  isEdit.value = false;
  resetForm();
  formVisible.value = true;
}

async function openEdit(row: ToolDTO) {
  isEdit.value = true;
  resetForm();
  form.id = row.id;
  form.name = row.name ?? '';
  form.description = row.description ?? '';
  form.type = row.type ?? 'HTTP';
  form.status = row.status ?? 'ENABLE';
  const cfg = row.config;
  if (cfg) {
    form.url = typeof cfg.url === 'string' ? cfg.url : '';
    form.method = typeof cfg.method === 'string' ? cfg.method : 'POST';
    form.headers =
      cfg.headers && typeof cfg.headers === 'object'
        ? JSON.stringify(cfg.headers, null, 2)
        : '';
  }
  form.inputSchema = row.inputSchema ?? undefined;
  form.outputSchema = row.outputSchema ?? undefined;
  formVisible.value = true;
}

async function handleSubmit() {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  const config: Record<string, unknown> = {
    url: form.url,
    method: form.method,
  };
  if (form.headers.trim()) {
    try {
      config.headers = JSON.parse(form.headers);
    } catch {
      message.error('请求头（headers）JSON 解析失败');
      return;
    }
  }
  const payload: ToolUpsertParams = {
    id: form.id,
    name: form.name,
    description: form.description || undefined,
    type: form.type,
    config,
    status: form.status,
  };
  if (form.inputSchema) {
    payload.inputSchema = form.inputSchema;
  }
  if (form.outputSchema) {
    payload.outputSchema = form.outputSchema;
  }
  formSaving.value = true;
  try {
    await upsertToolApi(payload);
    message.success(isEdit.value ? '更新成功' : '注册成功');
    formVisible.value = false;
    loadData();
  } catch {
    /* 错误提示由拦截器统一处理 */
  } finally {
    formSaving.value = false;
  }
}

/* ----------------------------- 详情 ----------------------------- */
const detailId = ref<number>();
const detailVisible = ref(false);

function openDetail(row: ToolDTO) {
  detailId.value = row.id;
  detailVisible.value = true;
}

/* ----------------------------- 测试调用 ----------------------------- */
const callVisible = ref(false);
const callLoading = ref(false);
const callId = ref<number>();
const callName = ref('');
const callParamsText = ref('{}');
const callResult = ref('');

function openCall(row: ToolDTO) {
  callId.value = row.id;
  callName.value = row.name ?? '';
  callParamsText.value = '{}';
  callResult.value = '';
  callVisible.value = true;
}

async function runCall() {
  if (callId.value === undefined) return;
  let params: Record<string, unknown> = {};
  if (callParamsText.value.trim()) {
    try {
      params = JSON.parse(callParamsText.value);
    } catch {
      message.error('入参 JSON 解析失败');
      return;
    }
  }
  const req: ToolCallParams = { id: callId.value, params };
  callLoading.value = true;
  try {
    const res = await callToolApi(req);
    callResult.value = res.result ?? '';
    message.success('调用成功');
  } catch {
    callResult.value = '';
  } finally {
    callLoading.value = false;
  }
}

onMounted(() => {
  loadWebOptions();
  loadData();
});
</script>

<template>
  <div>
    <!-- 查询 + 操作区 -->
    <div class="mb-4 flex flex-wrap items-center gap-3">
      <Form
        class="flex flex-wrap items-center gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="工具名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="工具名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="工具类型"
            :options="
              typeOptions.map((item) => ({ label: item.name, value: item.code }))
            "
            @change="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="状态"
            :options="
              statusOptions.map((item) => ({ label: item.name, value: item.code }))
            "
            @change="handleSearch"
          />
        </Form.Item>
      </Form>
      <Space>
        <Button type="primary" @click="handleSearch">查询</Button>
        <Button @click="handleReset">重置</Button>
        <Button type="primary" @click="openCreate">注册工具</Button>
      </Space>
    </div>

    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="{
        current: pager.current,
        pageSize: pager.pageSize,
        showSizeChanger: true,
        total,
      }"
      :scroll="{ x: 1300 }"
      row-key="id"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          {{ typeText((record as ToolDTO).type) }}
        </template>
        <template v-if="column.key === 'description'">
          <span :title="(record as ToolDTO).description">
            {{ descText((record as ToolDTO).description) }}
          </span>
        </template>
        <template v-if="column.key === 'config'">
          <span :title="toolConfigUrl((record as ToolDTO).config)">
            {{ toolConfigUrl((record as ToolDTO).config) }}
          </span>
        </template>
        <template v-if="column.key === 'inputSchema'">
          <span :title="formatToolSchema((record as ToolDTO).inputSchema)">
            {{
              formatToolSchema((record as ToolDTO).inputSchema).length > 30
                ? `${formatToolSchema((record as ToolDTO).inputSchema).slice(0, 30)}…`
                : formatToolSchema((record as ToolDTO).inputSchema)
            }}
          </span>
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="statusColor((record as ToolDTO).status)">
            {{ statusText((record as ToolDTO).status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime((record as ToolDTO).createTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Space>
            <Button size="small" type="link" @click="openDetail(record as ToolDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openEdit(record as ToolDTO)">
              编辑
            </Button>
            <Button size="small" type="link" @click="openCall(record as ToolDTO)">
              测试调用
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <!-- 注册 / 编辑抽屉 -->
    <Drawer
      v-model:open="formVisible"
      :title="isEdit ? '编辑工具' : '注册工具'"
      width="600px"
      @close="formVisible = false"
    >
      <Form ref="formRef" :model="form" :rules="rules" layout="vertical">
        <Form.Item label="工具名称" name="name">
          <Input v-model:value="form.name" placeholder="工具名称（租户内唯一）" />
        </Form.Item>
        <Form.Item label="描述" name="description">
          <Input.TextArea
            v-model:value="form.description"
            :rows="2"
            placeholder="一句话描述该工具的用途"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="form.type"
            :options="
              typeOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
        <Form.Item label="请求地址 (url)" name="url">
          <Input v-model:value="form.url" placeholder="https://example.com/api" />
        </Form.Item>
        <Form.Item label="请求方法 (method)">
          <Select v-model:value="form.method" :options="HTTP_METHODS.map((m) => ({ label: m, value: m }))" />
        </Form.Item>
        <Form.Item label="请求头 (headers, JSON)">
          <Input.TextArea
            v-model:value="form.headers"
            :rows="3"
            placeholder='{"Authorization":"Bearer xxx"}'
          />
        </Form.Item>
        <Form.Item label="入参 Schema">
          <ToolSchemaEditor v-model="form.inputSchema" />
        </Form.Item>
        <Form.Item label="出参 Schema">
          <ToolSchemaEditor v-model="form.outputSchema" />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="form.status"
            :options="
              statusOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
      </Form>
      <template #footer>
        <Space>
          <Button @click="formVisible = false">取消</Button>
          <Button :loading="formSaving" type="primary" @click="handleSubmit">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailVisible"
      placement="right"
      title="工具详情"
      width="640px"
    >
      <RegisteredDetail :id="detailId" />
    </Drawer>

    <!-- 测试调用 -->
    <Modal
      v-model:open="callVisible"
      :confirm-loading="callLoading"
      title="测试调用"
      width="640px"
      ok-text="调用"
      @ok="runCall"
    >
      <div class="mb-2 text-sm text-muted-foreground">
        工具：<span class="font-medium">{{ callName }}</span>
        <span class="ml-2">（id={{ callId }}）</span>
      </div>
      <div class="mb-1 text-xs text-muted-foreground">入参 (JSON)</div>
      <Input.TextArea
        v-model:value="callParamsText"
        :rows="5"
        placeholder='{"key":"value"}'
      />
      <div class="mb-1 mt-3 text-xs text-muted-foreground">调用结果</div>
      <pre
        class="max-h-72 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
        >{{ callResult || '（尚未调用）' }}</pre>
    </Modal>
  </div>
</template>
