<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  KnowledgeCollectionDTO,
  KnowledgeDocumentDTO,
  KnowledgeDocumentProcessingStatus,
  KnowledgeDTO,
  KnowledgeDocumentPageQuery,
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
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getKnowledgeCollectionListApi,
  getKnowledgeDocumentChunkStrategyOptions,
  getKnowledgeDocumentPageApi,
  getKnowledgeDocumentParserTypeOptions,
  getKnowledgeDocumentProcessingStatusOptions,
  getKnowledgeDocumentStatusOptions,
  getKnowledgeListApi,
  reprocessKnowledgeDocumentApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import KnowledgeDocumentDetail from './detail.vue';
import KnowledgeDocumentUpsert from './upsert.vue';

const queryForm = reactive<{
  knowledgeCollectionId?: number;
  knowledgeId?: number;
  status?: EnableStatus;
  titleLike?: string;
}>({
  titleLike: undefined,
  knowledgeId: undefined,
  knowledgeCollectionId: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<KnowledgeDocumentDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
/** 处理状态字典（PENDING / PROCESSING / PROCESSED / FAILED） */
const processingStatusOptions = ref<WebOption[]>([]);
/** 解析器类型字典（TIKA / DOCLING，前端内置） */
const parserTypeOptions = getKnowledgeDocumentParserTypeOptions();
/** 分片策略字典（前端内置） */
const chunkStrategyOptions = getKnowledgeDocumentChunkStrategyOptions();
/** 知识库 ID → 名称 */
const knowledgeMap = ref<Map<number, string>>(new Map());
/** 知识集合 ID → 名称 */
const collectionMap = ref<Map<number, string>>(new Map());

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();
/** 正在重新解析的文档 ID（用于行内按钮 loading） */
const reprocessingId = ref<number>();

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 处理状态文案（web-options processingStatuses） */
function processingStatusText(status?: KnowledgeDocumentProcessingStatus) {
  return (
    processingStatusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 处理状态标签配色 */
function processingStatusColor(status?: KnowledgeDocumentProcessingStatus) {
  switch (status) {
    case 'FAILED': {
      return 'error';
    }
    case 'PENDING': {
      return 'default';
    }
    case 'PROCESSED': {
      return 'success';
    }
    case 'PROCESSING': {
      return 'processing';
    }
    default: {
      return 'default';
    }
  }
}

/** 解析器类型文案（列表展示用短名，未配置时显示 -） */
function parserTypeText(row: KnowledgeDocumentDTO) {
  if (!row.parserType) {
    return '-';
  }
  return parserTypeOptions.find((item) => item.code === row.parserType)?.name ?? row.parserType;
}

/** 分片策略文案 */
function chunkStrategyText(row: KnowledgeDocumentDTO) {
  if (!row.chunkStrategy) {
    return '-';
  }
  return (
    chunkStrategyOptions.find((item) => item.code === row.chunkStrategy)?.name ?? row.chunkStrategy
  );
}

function knowledgeName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return knowledgeMap.value.get(id) ?? `（${id}）`;
}

function collectionName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return collectionMap.value.get(id) ?? `（${id}）`;
}

const columns: TableColumnsType = [
  { dataIndex: 'title', key: 'title', title: '文档标题', width: 200, ellipsis: true },
  { dataIndex: 'knowledgeId', key: 'knowledgeId', title: '所属知识库', width: 180 },
  { dataIndex: 'knowledgeCollectionId', key: 'knowledgeCollectionId', title: '所属集合', width: 180 },
  { dataIndex: 'fileUrl', key: 'fileUrl', title: '文件地址', width: 240, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'processingStatus', key: 'processingStatus', title: '处理状态', width: 120 },
  { dataIndex: 'parserType', key: 'parserType', title: '解析器', width: 180 },
  { dataIndex: 'chunkStrategy', key: 'chunkStrategy', title: '分片策略', width: 160 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 230,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { titleLike, knowledgeId, knowledgeCollectionId, status } = queryForm;
    const params: KnowledgeDocumentPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (titleLike) {
      params.titleLike = titleLike;
    }
    if (knowledgeId !== undefined) {
      params.knowledgeId = knowledgeId;
    }
    if (knowledgeCollectionId !== undefined) {
      params.knowledgeCollectionId = knowledgeCollectionId;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getKnowledgeDocumentPageApi(params);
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
  queryForm.titleLike = undefined;
  queryForm.knowledgeId = undefined;
  queryForm.knowledgeCollectionId = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: KnowledgeDocumentDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: KnowledgeDocumentDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/**
 * 重新解析文档（仅处理失败 FAILED 的行可用）
 * @description 调 /reprocess 同步执行解析与向量化，完成后刷新列表
 */
function handleReprocess(row: KnowledgeDocumentDTO) {
  if (row.id === undefined) {
    return;
  }
  const id = row.id;
  Modal.confirm({
    cancelText: '取消',
    content: `确认重新解析文档「${row.title ?? id}」？将重新下载文件、解析切片并写入向量。`,
    okText: '确认',
    title: '重新解析',
    onOk: async () => {
      reprocessingId.value = id;
      try {
        const updated = await reprocessKnowledgeDocumentApi(id);
        if (updated?.processingStatus === 'FAILED') {
          message.warning('重新解析失败，请检查文件或知识库向量配置');
        } else {
          message.success('重新解析成功');
        }
        loadData();
      } finally {
        reprocessingId.value = undefined;
      }
    },
  });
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

const upsertRef = ref<InstanceType<typeof KnowledgeDocumentUpsert>>();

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
  getKnowledgeDocumentStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getKnowledgeDocumentProcessingStatusOptions().then((options) => {
    processingStatusOptions.value = options;
  });
  getKnowledgeListApi().then((list: KnowledgeDTO[]) => {
    knowledgeMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
  });
  getKnowledgeCollectionListApi().then((list: KnowledgeCollectionDTO[]) => {
    collectionMap.value = new Map<number, string>(list.map((item) => [item.id, item.name ?? '']));
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="标题" name="titleLike">
          <Input
            v-model:value="queryForm.titleLike"
            allow-clear
            class="w-44"
            placeholder="文档标题模糊匹配"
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
        <Form.Item label="集合" name="knowledgeCollectionId">
          <Select
            v-model:value="queryForm.knowledgeCollectionId"
            allow-clear
            class="w-44"
            placeholder="请选择集合"
            :options="[...collectionMap].map(([value, label]) => ({ label, value }))"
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
        <Button type="primary" @click="openCreate()">上传文档</Button>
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
        :scroll="{ x: 1740 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'knowledgeId'">
            {{ knowledgeName((record as KnowledgeDocumentDTO).knowledgeId) }}
          </template>
          <template v-if="column.key === 'knowledgeCollectionId'">
            {{ collectionName((record as KnowledgeDocumentDTO).knowledgeCollectionId) }}
          </template>
          <template v-if="column.key === 'fileUrl'">
            <span :title="(record as KnowledgeDocumentDTO).fileUrl || '-'">
              {{ (record as KnowledgeDocumentDTO).fileUrl || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as KnowledgeDocumentDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as KnowledgeDocumentDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'processingStatus'">
            <Tag :color="processingStatusColor((record as KnowledgeDocumentDTO).processingStatus)">
              {{ processingStatusText((record as KnowledgeDocumentDTO).processingStatus) }}
            </Tag>
          </template>
          <template v-if="column.key === 'parserType'">
            {{ parserTypeText(record as KnowledgeDocumentDTO) }}
          </template>
          <template v-if="column.key === 'chunkStrategy'">
            {{ chunkStrategyText(record as KnowledgeDocumentDTO) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as KnowledgeDocumentDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as KnowledgeDocumentDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as KnowledgeDocumentDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as KnowledgeDocumentDTO)">
                修改
              </Button>
              <Button
                v-if="(record as KnowledgeDocumentDTO).processingStatus === 'FAILED'"
                size="small"
                type="link"
                :loading="reprocessingId === (record as KnowledgeDocumentDTO).id"
                @click="handleReprocess(record as KnowledgeDocumentDTO)"
              >
                重新解析
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="文档详情" width="720px">
      <KnowledgeDocumentDetail v-if="detailOpen" :id="detailId!" />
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
      :title="upsertId === undefined ? '上传文档' : '修改文档'"
      width="720px"
    >
      <KnowledgeDocumentUpsert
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
