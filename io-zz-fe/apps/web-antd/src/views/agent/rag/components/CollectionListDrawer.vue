<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  KnowledgeCollectionDTO,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref, watch } from 'vue';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getKnowledgeCollectionDistanceOptions,
  getKnowledgeCollectionPageApi,
  getKnowledgeCollectionStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import KnowledgeCollectionDetail from '../collection/detail.vue';
import KnowledgeCollectionUpsert from '../collection/upsert.vue';

const props = withDefaults(
  defineProps<{
    /** 所属知识库 ID，决定展示哪个知识库下的集合（数据集）列表 */
    knowledgeId?: number;
    /** 抽屉开关（v-model:open） */
    open?: boolean;
    /** 抽屉标题 */
    title?: string;
  }>(),
  { open: false, knowledgeId: undefined, title: '数据集（集合）' },
);

const emit = defineEmits<{
  /** 开关变化（v-model:open） */
  'update:open': [value: boolean];
}>();

const queryForm = reactive<{
  nameLike?: string;
  status?: EnableStatus;
}>({
  nameLike: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<KnowledgeCollectionDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const distanceOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof KnowledgeCollectionUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '集合名称', width: 200, ellipsis: true },
  { dataIndex: 'embeddingDim', key: 'embeddingDim', title: '向量维度', width: 110 },
  { dataIndex: 'distance', key: 'distance', title: '距离度量', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 150,
  },
];

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function distanceText(distance?: string) {
  return distanceOptions.value.find((item) => item.code === distance)?.name ?? distance ?? '-';
}

async function loadData() {
  const knowledgeId = props.knowledgeId;
  if (knowledgeId === undefined) {
    records.value = [];
    total.value = 0;
    return;
  }
  loading.value = true;
  try {
    const { nameLike, status } = queryForm;
    const params: {
      knowledgeId: number;
      nameLike?: string;
      page: number;
      pageSize: number;
      status?: EnableStatus;
    } = {
      knowledgeId,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getKnowledgeCollectionPageApi(params);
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
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: KnowledgeCollectionDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: KnowledgeCollectionDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 从详情抽屉跳转修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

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

watch(
  () => [props.open, props.knowledgeId],
  ([open]) => {
    if (open) {
      queryForm.nameLike = undefined;
      queryForm.status = undefined;
      pager.current = 1;
      loadData();
    }
  },
  { immediate: true },
);

onMounted(() => {
  getKnowledgeCollectionStatusOptions()
    .then((options) => {
      statusOptions.value = options;
    })
    .catch(() => {
      statusOptions.value = [];
    });
  getKnowledgeCollectionDistanceOptions()
    .then((options) => {
      distanceOptions.value = options;
    })
    .catch(() => {
      distanceOptions.value = [];
    });
});
</script>

<template>
  <Drawer
    :open="open"
    placement="right"
    :title="title"
    width="1040px"
    @update:open="(value: boolean) => emit('update:open', value)"
  >
    <div class="mb-3 flex justify-end">
      <Button type="primary" @click="openCreate()">新增数据集</Button>
    </div>

    <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
      <Form.Item label="名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="集合名称模糊匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-36"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      :scroll="{ x: 900 }"
      row-key="id"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'embeddingDim'">
          {{ (record as KnowledgeCollectionDTO).embeddingDim ?? '-' }}
        </template>
        <template v-if="column.key === 'distance'">
          {{ distanceText((record as KnowledgeCollectionDTO).distance) }}
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="(record as KnowledgeCollectionDTO).status === 'ENABLE' ? 'success' : 'default'">
            {{ statusText((record as KnowledgeCollectionDTO).status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime((record as KnowledgeCollectionDTO).createTime) }}
        </template>
        <template v-if="column.key === 'modifyTime'">
          {{ formatDateTime((record as KnowledgeCollectionDTO).modifyTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Space>
            <Button size="small" type="link" @click="openDetail(record as KnowledgeCollectionDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openEdit(record as KnowledgeCollectionDTO)">
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <!-- 集合详情（抽屉内再嵌一层） -->
    <Drawer v-model:open="detailOpen" placement="right" title="集合详情" width="720px">
      <KnowledgeCollectionDetail v-if="detailOpen" :id="detailId!" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改数据集（抽屉内再嵌一层） -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增数据集' : '修改数据集'"
      width="520px"
    >
      <KnowledgeCollectionUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :knowledge-id="knowledgeId"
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
  </Drawer>
</template>
