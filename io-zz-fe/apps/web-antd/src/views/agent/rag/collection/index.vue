<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  KnowledgeCollectionDistance,
  KnowledgeCollectionDTO,
  KnowledgeCollectionPageQuery,
  KnowledgeDTO,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getKnowledgeCollectionDistanceOptions,
  getKnowledgeCollectionPageApi,
  getKnowledgeCollectionStatusOptions,
  getKnowledgeListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import KnowledgeCollectionDetail from './detail.vue';
import KnowledgeCollectionUpsert from './upsert.vue';

const queryForm = reactive<{
  knowledgeId?: number;
  nameLike?: string;
  status?: EnableStatus;
}>({
  nameLike: undefined,
  knowledgeId: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<KnowledgeCollectionDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const distanceOptions = ref<WebOption[]>([]);
/** 知识库 ID → 名称 */
const knowledgeMap = ref<Map<number, string>>(new Map());

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function distanceText(distance?: KnowledgeCollectionDistance) {
  return distanceOptions.value.find((item) => item.code === distance)?.name ?? distance ?? '-';
}

function knowledgeName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return knowledgeMap.value.get(id) ?? `（${id}）`;
}

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '集合名称', width: 200, ellipsis: true },
  { dataIndex: 'knowledgeId', key: 'knowledgeId', title: '所属知识库', width: 180 },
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
    width: 160,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, knowledgeId, status } = queryForm;
    const params: KnowledgeCollectionPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (knowledgeId !== undefined) {
      params.knowledgeId = knowledgeId;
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
  queryForm.knowledgeId = undefined;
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

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

const upsertRef = ref<InstanceType<typeof KnowledgeCollectionUpsert>>();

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
  getKnowledgeCollectionStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getKnowledgeCollectionDistanceOptions().then((options) => {
    distanceOptions.value = options;
  });
  getKnowledgeListApi().then((list: KnowledgeDTO[]) => {
    knowledgeMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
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
            placeholder="集合名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="知识库" name="knowledgeId">
          <Select
            v-model:value="queryForm.knowledgeId"
            allow-clear
            class="w-44"
            placeholder="请选择知识库"
            :options="[...knowledgeMap].map(([value, label]) => ({ label, value }))"
            @change="handleSearch"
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

      <!-- 表头操作 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate()">新增集合</Button>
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
        :scroll="{ x: 1120 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'knowledgeId'">
            {{ knowledgeName((record as KnowledgeCollectionDTO).knowledgeId) }}
          </template>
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
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="集合详情" width="720px">
      <KnowledgeCollectionDetail v-if="detailOpen" :id="detailId!" />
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
      :title="upsertId === undefined ? '新增集合' : '修改集合'"
      width="520px"
    >
      <KnowledgeCollectionUpsert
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
  </Page>
</template>
