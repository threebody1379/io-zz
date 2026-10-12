<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  KnowledgeCollectionDistance,
  KnowledgeDataSourceCollectionDetail,
  KnowledgeDataSourceDTO,
  KnowledgeDataSourcePageQuery,
  KnowledgeDataSourceType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Empty, Form, Input, Menu, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getKnowledgeCollectionDistanceOptions,
  getKnowledgeDataSourceCollectionDetailApi,
  getKnowledgeDataSourceCollectionsApi,
  getKnowledgeDataSourcePageApi,
  getKnowledgeDataSourceStatusOptions,
  getKnowledgeDataSourceTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import KnowledgeDataSourceDetail from './detail.vue';
import KnowledgeDataSourceUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  type?: KnowledgeDataSourceType;
}>({
  code: undefined,
  nameLike: undefined,
  type: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<KnowledgeDataSourceDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const datasetOpen = ref(false);
const datasetCode = ref<string>();
const collections = ref<string[]>([]);
const collectionsLoading = ref(false);
const collectionDetail = ref<KnowledgeDataSourceCollectionDetail>();
const collectionDetailName = ref<string>();
const collectionDetailLoading = ref(false);
const distanceOptions = ref<WebOption[]>([]);

function distanceText(distance?: KnowledgeCollectionDistance) {
  return distanceOptions.value.find((item) => item.code === distance)?.name ?? distance ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function typeText(type?: KnowledgeDataSourceType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '数据源名称', width: 200, ellipsis: true },
  { dataIndex: 'code', key: 'code', title: '数据源编码', width: 180, ellipsis: true },
  { dataIndex: 'type', key: 'type', title: '类型', width: 120 },
  { dataIndex: 'url', key: 'url', title: '访问地址', width: 280, ellipsis: true },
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
    const { code, nameLike, type, status } = queryForm;
    const params: KnowledgeDataSourcePageQuery = {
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
    const pageData = await getKnowledgeDataSourcePageApi(params);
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

function openDetail(row: KnowledgeDataSourceDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: KnowledgeDataSourceDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openDatasetByCode(code?: string) {
  if (!code) {
    return;
  }
  datasetCode.value = code;
  datasetOpen.value = true;
  collections.value = [];
  collectionDetail.value = undefined;
  collectionDetailName.value = undefined;
  loadCollections();
}

async function loadCollections() {
  const code = datasetCode.value;
  if (!code) {
    return;
  }
  collectionsLoading.value = true;
  try {
    collections.value = (await getKnowledgeDataSourceCollectionsApi({ code })) ?? [];
  } finally {
    collectionsLoading.value = false;
  }
}

async function viewCollection(name: string) {
  const code = datasetCode.value;
  if (!code) {
    return;
  }
  collectionDetailName.value = name;
  collectionDetailLoading.value = true;
  try {
    const detail = await getKnowledgeDataSourceCollectionDetailApi({ code, collectionName: name });
    // 后端不再返回集合名，按请求参数回填用于展示
    collectionDetail.value = { ...detail, collectionName: name };
  } finally {
    collectionDetailLoading.value = false;
  }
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

const upsertRef = ref<InstanceType<typeof KnowledgeDataSourceUpsert>>();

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
  getKnowledgeDataSourceStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getKnowledgeDataSourceTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getKnowledgeCollectionDistanceOptions().then((options) => {
    distanceOptions.value = options;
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
            placeholder="数据源名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="数据源编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        <Button type="primary" @click="openCreate()">新增数据源</Button>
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
        :scroll="{ x: 1260 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            <Tag>{{ typeText((record as KnowledgeDataSourceDTO).type) }}</Tag>
          </template>
          <template v-if="column.key === 'url'">
            <span :title="(record as KnowledgeDataSourceDTO).url || '-'">
              {{ (record as KnowledgeDataSourceDTO).url || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as KnowledgeDataSourceDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as KnowledgeDataSourceDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as KnowledgeDataSourceDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as KnowledgeDataSourceDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as KnowledgeDataSourceDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as KnowledgeDataSourceDTO)">
                      修改
                    </Menu.Item>
                    <Menu.Item
                      key="dataset"
                      @click="openDatasetByCode((record as KnowledgeDataSourceDTO).code)"
                    >
                      查看数据集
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
    <Drawer v-model:open="detailOpen" placement="right" title="数据源详情" width="600px">
      <KnowledgeDataSourceDetail v-if="detailOpen" :id="detailId!" />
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
      :title="upsertId === undefined ? '新增数据源' : '修改数据源'"
      width="520px"
    >
      <KnowledgeDataSourceUpsert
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

    <!-- 数据集（集合）抽屉 -->
    <Drawer v-model:open="datasetOpen" placement="right" title="数据集（集合）" width="720px">
      <div class="flex h-full gap-4">
        <div class="w-64 shrink-0 overflow-auto border-r pr-3">
          <div v-if="collectionsLoading" class="text-gray-400">加载中...</div>
          <Empty v-else-if="!collections.length" description="暂无数据集" />
          <ul v-else class="space-y-1">
            <li v-for="name in collections" :key="name">
              <Button
                :type="collectionDetailName === name ? 'primary' : 'default'"
                block
                class="text-left"
                size="small"
                @click="viewCollection(name)"
              >
                {{ name }}
              </Button>
            </li>
          </ul>
        </div>
        <div class="flex-1 overflow-auto">
          <div v-if="collectionDetailLoading" class="text-gray-400">加载中...</div>
          <Empty v-else-if="!collectionDetail" description="请选择左侧集合查看详情" />
          <div v-else class="space-y-4">
            <div class="text-sm font-semibold">{{ collectionDetail.collectionName || '-' }}</div>
            <div class="grid grid-cols-2 gap-x-4 gap-y-3">
              <div>
                <div class="text-xs text-muted-foreground">状态</div>
                <div class="mt-1 text-sm">{{ collectionDetail.status || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">已索引点数</div>
                <div class="mt-1 text-sm">{{ collectionDetail.pointsCount ?? '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">段数量</div>
                <div class="mt-1 text-sm">{{ collectionDetail.segmentsCount ?? '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">向量维度</div>
                <div class="mt-1 text-sm">{{ collectionDetail.embeddingDim ?? '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">距离度量方式</div>
                <div class="mt-1 text-sm">{{ distanceText(collectionDetail.distance) }}</div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </Drawer>
  </Page>
</template>
