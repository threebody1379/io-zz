<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  ProviderModelDTO,
  ProviderModelFeature,
  ProviderModelPageQuery,
  ProviderModelType,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getProviderModelFeatureOptions,
  getProviderModelPageApi,
  getProviderModelTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import ModelDetail from './detail.vue';
import ModelUpsert from './upsert.vue';

const props = defineProps<{
  /** 所属凭证 ID（嵌入模式由父组件传入；独立页面模式从路由 query 读取） */
  credentialId?: number;
  /** 嵌入模式：隐藏页面级标题栏 */
  embedded?: boolean;
}>();

const route = useRoute();

/** 实际使用的凭证 ID：prop 优先，其次路由 query */
const effectiveCredentialId = computed<number | undefined>(() => {
  if (props.credentialId !== undefined) {
    return props.credentialId;
  }
  const raw = route.query.credentialId;
  if (typeof raw === 'string') {
    const n = Number(raw);
    return Number.isFinite(n) && n > 0 ? n : undefined;
  }
  return undefined;
});

const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<ProviderModelDTO[]>([]);
const total = ref(0);

const detailOpen = ref(false);
const detailId = ref<number>();

const upsertOpen = ref(false);
const upsertId = ref<number>();

/** 查询区域 */
const queryForm = reactive<{
  nameLike?: string;
  type?: ProviderModelType;
}>({
  nameLike: undefined,
  type: undefined,
});

function typeText(type?: ProviderModelType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function featureTexts(features?: ProviderModelFeature[]) {
  const list = features ?? [];
  if (!list.length) {
    return '无';
  }
  return list
    .map((item) => featureOptions.value.find((o) => o.code === item)?.name ?? item)
    .join('、');
}

function statusText(status?: EnableStatus) {
  return status === 'ENABLE' ? '启用' : status === 'DISABLE' ? '禁用' : '-';
}

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '模型编码', width: 160, ellipsis: true },
  { dataIndex: 'name', key: 'name', title: '模型名称', width: 160, ellipsis: true },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'weight', key: 'weight', title: '权重', width: 90 },
  { dataIndex: 'maxContextTokens', key: 'maxContextTokens', title: '最大上下文', width: 110 },
  { dataIndex: 'features', key: 'features', title: '能力特性', width: 200, ellipsis: true },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 120,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const credentialId = effectiveCredentialId.value;
    if (credentialId === undefined) {
      records.value = [];
      total.value = 0;
      return;
    }
    const params: ProviderModelPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      credentialId,
    };
    if (queryForm.nameLike) {
      params.nameLike = queryForm.nameLike;
    }
    if (queryForm.type) {
      params.type = queryForm.type;
    }
    const pageData = await getProviderModelPageApi(params);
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
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: ProviderModelDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: ProviderModelDTO) {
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

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof ModelUpsert>>();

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

/** 嵌入模式下 credentialId 变化时重新加载 */
watch(
  () => props.credentialId,
  () => {
    if (props.embedded) {
      pager.current = 1;
      loadData();
    }
  },
);

onMounted(() => {
  loadData();
  getProviderModelTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getProviderModelFeatureOptions().then((options) => {
    featureOptions.value = options;
  });
});
</script>

<template>
  <Page v-if="!embedded">
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="模型名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="模型名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="模型类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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

      <div class="mb-3 flex items-center justify-between">
        <span class="text-sm text-muted-foreground">模型管理 · 凭证 #{{ effectiveCredentialId }}</span>
        <Button type="primary" @click="openCreate">新增模型</Button>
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
        :scroll="{ x: 1200 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText((record as ProviderModelDTO).type) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as ProviderModelDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as ProviderModelDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'weight'">
            {{ (record as ProviderModelDTO).weight ?? '-' }}
          </template>
          <template v-if="column.key === 'maxContextTokens'">
            {{ (record as ProviderModelDTO).maxContextTokens ?? '-' }}
          </template>
          <template v-if="column.key === 'features'">
            <span :title="featureTexts((record as ProviderModelDTO).features)">
              {{ featureTexts((record as ProviderModelDTO).features) }}
            </span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as ProviderModelDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as ProviderModelDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as ProviderModelDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>
  </Page>

  <!-- 嵌入模式 -->
  <div v-else>
    <div class="mb-3 flex items-center justify-between">
      <span class="text-sm text-muted-foreground">共 {{ total }} 个模型</span>
      <Space>
        <Button size="small" type="primary" @click="openCreate">新增模型</Button>
        <Button size="small" @click="loadData">刷新</Button>
      </Space>
    </div>
    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="{ current: pager.current, pageSize: pager.pageSize, showSizeChanger: true, total }"
      :scroll="{ x: 1150 }"
      size="small"
      row-key="id"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          {{ typeText((record as ProviderModelDTO).type) }}
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="(record as ProviderModelDTO).status === 'ENABLE' ? 'success' : 'default'">
            {{ statusText((record as ProviderModelDTO).status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'weight'">
          {{ (record as ProviderModelDTO).weight ?? '-' }}
        </template>
        <template v-if="column.key === 'maxContextTokens'">
          {{ (record as ProviderModelDTO).maxContextTokens ?? '-' }}
        </template>
        <template v-if="column.key === 'features'">
          <span :title="featureTexts((record as ProviderModelDTO).features)">
            {{ featureTexts((record as ProviderModelDTO).features) }}
          </span>
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime((record as ProviderModelDTO).createTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Space>
            <Button size="small" type="link" @click="openDetail(record as ProviderModelDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openEdit(record as ProviderModelDTO)">
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>
  </div>

  <!-- 详情抽屉 -->
  <Drawer v-model:open="detailOpen" placement="right" title="模型详情" width="720px">
    <ModelDetail :id="detailId" />
    <template #footer>
      <Button type="primary" @click="goEditFromDetail">修改</Button>
    </template>
  </Drawer>

  <!-- 新增/修改抽屉 -->
  <Drawer
    v-model:open="upsertOpen"
    placement="right"
    :title="upsertId === undefined ? '新增模型' : '修改模型'"
    width="720px"
  >
    <ModelUpsert
      v-if="upsertOpen"
      ref="upsertRef"
      :id="upsertId"
      :credential-id="effectiveCredentialId"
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
</template>