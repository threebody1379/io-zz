<script setup lang="ts">
/**
 * 报表数据集：可复用的查询定义（DSL / 手写 SPL）。
 * @description 列表报表与大数据屏的图表都从这里取数，因此数据集单独维护；
 * 报表定义只保存「引用哪个数据集 + 怎么展示」。
 */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  ReportCategoryTreeNode,
  ReportDatasetDTO,
  ReportDatasetPageQuery,
  ReportResult,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Empty,
  Form,
  Input,
  message,
  Select,
  Space,
  Table,
  Tag,
  TreeSelect,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  executeReportDatasetApi,
  getReportCategoryTreeApi,
  getReportDatasetPageApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import DatasetUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  categoryId?: number;
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
}>({
  code: undefined,
  nameLike: undefined,
  categoryId: undefined,
  status: undefined,
});

/** ---------- 数据集分类（复用报表分类树） ---------- */
const categoryTree = ref<ReportCategoryTreeNode[]>([]);

const categoryNameMap = computed(() => {
  const map = new Map<number, string>();
  const walk = (nodes: ReportCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      map.set(node.id, node.name);
      if (node.children?.length) {
        walk(node.children);
      }
    });
  };
  walk(categoryTree.value);
  return map;
});

interface CategoryTreeOption {
  label: string;
  value: number;
  children?: CategoryTreeOption[];
}

function toCategoryOptions(
  nodes: ReportCategoryTreeNode[],
): CategoryTreeOption[] {
  return nodes.map((node) => ({
    label: node.name,
    value: node.id,
    children: node.children?.length
      ? toCategoryOptions(node.children)
      : undefined,
  }));
}

const categoryTreeOptions = computed(() =>
  toCategoryOptions(categoryTree.value),
);

async function loadCategories() {
  categoryTree.value = await getReportCategoryTreeApi({ status: 'ENABLE' });
}

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<ReportDatasetDTO[]>([]);
const total = ref(0);

/** ---------- 数据集编辑抽屉 ---------- */
const editorOpen = ref(false);
const editorId = ref<number>();
const editorRef = ref<InstanceType<typeof DatasetUpsert>>();

const editorTitle = computed(() =>
  editorId.value === undefined ? '新增数据集' : '编辑数据集',
);

const columns: TableColumnsType = [
  // 编码为 D+时间戳+随机数（17 位），宽度按整串展示留足，避免换行/截断
  { dataIndex: 'code', key: 'code', title: '数据集编码', width: 210 },
  { dataIndex: 'name', key: 'name', title: '数据集名称', minWidth: 180 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 140 },
  { dataIndex: 'dataSource', key: 'dataSource', title: '数据源', width: 150 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 160,
  },
];

function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, categoryId, status } = queryForm;
    const params: ReportDatasetPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    // 空串会被当成查询条件，只传有值字段
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (categoryId) {
      params.categoryId = categoryId;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getReportDatasetPageApi(params);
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
  queryForm.categoryId = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openCreate() {
  editorId.value = undefined;
  editorOpen.value = true;
}

function openEdit(record: ReportDatasetDTO) {
  editorId.value = record.id as number;
  editorOpen.value = true;
}

async function handleSaved() {
  editorOpen.value = false;
  message.success('数据集已保存');
  await loadData();
}

/** ---------- 执行预览抽屉 ---------- */
const resultOpen = ref(false);
const resultLoading = ref(false);
const resultTitle = ref('');
const datasetResult = ref<ReportResult>();

const resultColumns = computed<TableColumnsType>(() =>
  (datasetResult.value?.columns ?? []).map((column) => ({
    dataIndex: column.name,
    key: column.name,
    title: column.label || column.name,
    ellipsis: true,
    width: 160,
  })),
);

const resultRows = computed(() =>
  (datasetResult.value?.rows ?? []).map((row, index) => ({
    __key: index,
    ...row,
  })),
);

async function handleExecute(record: ReportDatasetDTO) {
  resultTitle.value = record.name ?? record.code ?? '';
  resultOpen.value = true;
  resultLoading.value = true;
  datasetResult.value = undefined;
  try {
    datasetResult.value = await executeReportDatasetApi({
      id: record.id as number,
      limitSize: 500,
    });
  } catch {
    message.error('数据集执行失败，请检查数据源与查询配置');
  } finally {
    resultLoading.value = false;
  }
}

onMounted(() => {
  loadCategories();
  loadData();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          数据集维护可复用的查询口径：列表报表引用一个数据集，大屏按组件引用多个数据集
        </span>
      </template>
      <Form.Item label="数据集名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="模糊匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-40"
          placeholder="精确匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="分类" name="categoryId">
        <TreeSelect
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-48"
          placeholder="全部分类"
          :tree-data="categoryTreeOptions"
          tree-default-expand-all
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="全部"
          :options="ENABLE_STATUS_OPTIONS"
          :field-names="{ label: 'name', value: 'code' }"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增数据集</Button>
      </template>

      <Table
        row-key="id"
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          total,
          showSizeChanger: true,
          showTotal: (count: number) => `共 ${count} 条`,
        }"
        :scroll="{ x: 1200 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'categoryId'">
            {{ categoryNameMap.get((record as ReportDatasetDTO).categoryId as number) ?? '-' }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="(record as ReportDatasetDTO).status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText((record as ReportDatasetDTO).status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as ReportDatasetDTO).modifyTime) || '-' }}
          </template>
          <template v-else-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as ReportDatasetDTO)"
              >
                编辑
              </Button>
              <Button
                size="small"
                type="link"
                @click="handleExecute(record as ReportDatasetDTO)"
              >
                执行
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="editorOpen"
      destroy-on-close
      :title="editorTitle"
      :width="1120"
      :body-style="{ paddingBottom: '24px' }"
    >
      <DatasetUpsert
        v-if="editorOpen"
        ref="editorRef"
        :id="editorId"
        @success="handleSaved"
      />
      <template #footer>
        <Space>
          <Button @click="editorOpen = false">取消</Button>
          <Button
            :loading="editorRef?.saving"
            type="primary"
            @click="editorRef?.submit()"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="resultOpen"
      destroy-on-close
      :title="`执行结果：${resultTitle}`"
      :width="1000"
    >
      <div class="mb-3 flex items-center gap-2">
        <Tag color="blue">共 {{ datasetResult?.rowCount ?? 0 }} 行</Tag>
        <span class="text-xs text-muted-foreground">
          耗时 {{ datasetResult?.elapsedMillis ?? 0 }} ms
        </span>
      </div>
      <Table
        v-if="resultColumns.length > 0"
        row-key="__key"
        size="small"
        :columns="resultColumns"
        :data-source="resultRows"
        :loading="resultLoading"
        :pagination="{
          pageSize: 20,
          showSizeChanger: true,
          showTotal: (count: number) => `共 ${count} 行`,
        }"
        :scroll="{ x: 900 }"
      />
      <Empty
        v-else-if="!resultLoading"
        description="暂无数据（请确认数据集已配置 DSL 且数据源可用）"
      />
    </Drawer>
  </Page>
</template>
