<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { ScreenRows } from './screen/types';

import type {
  EnableStatus,
  ReportCategoryTreeNode,
  ReportDatasetDTO,
  ReportDefDTO,
  ReportDefPageQuery,
  ReportResult,
  ReportScreenConfig,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Empty,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
  TreeSelect,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  executeReportApi,
  executeReportDatasetApi,
  getReportCategoryTreeApi,
  getReportDatasetListApi,
  getReportDefDetailApi,
  getReportDefPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import { MODE_TEXT } from './constants';
import ListDesigner from './list/upsert.vue';
import ScreenViewer from './screen/screen-viewer.vue';
import { parseScreenConfig } from './screen/types';
import ScreenEditor from './screen/upsert.vue';

const router = useRouter();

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

/** ---------- 报表分类（动态树形分类） ---------- */
const categoryTree = ref<ReportCategoryTreeNode[]>([]);

/** 分类 id → 名称，表格列展示用 */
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

/** 分类树 → TreeSelect 选项 */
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
const records = ref<ReportDefDTO[]>([]);
const total = ref(0);

/** ---------- 列表报表设计器（窄抽屉） ---------- */
const listOpen = ref(false);
/** 编辑时的报表 ID，undefined 表示新增 */
const listId = ref<number>();
const listRef = ref<InstanceType<typeof ListDesigner>>();

const listTitle = computed(() =>
  listId.value === undefined ? '新增表格' : '编辑表格',
);

/** ---------- 大屏报表设计页（整页深色画布） ---------- */
const screenEditorOpen = ref(false);
const screenId = ref<number>();

/** ---------- 查看表格（结果数据抽屉） ---------- */
const resultOpen = ref(false);
const resultLoading = ref(false);
const resultTitle = ref('');
const reportResult = ref<ReportResult>();

/** 数据集列表：表格列展示 + 新增报表时选择 */
const datasets = ref<ReportDatasetDTO[]>([]);
/** 数据集 id → 名称（表格列展示） */
const datasetNames = ref<Record<number, string>>({});

const columns: TableColumnsType = [
  // 编码为 R+时间戳+随机数（17 位），宽度按整串展示留足
  { dataIndex: 'code', key: 'code', title: '报表编码', width: 210 },
  { dataIndex: 'name', key: 'name', title: '报表名称', minWidth: 180 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 130 },
  { dataIndex: 'mode', key: 'mode', title: '模式', width: 90 },
  { dataIndex: 'datasetId', key: 'datasetId', title: '数据集', width: 180 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 190,
  },
];

/** 执行结果动态列（数据集已配置字段显示名，直接取结果列标签） */
const resultColumns = computed<TableColumnsType>(() =>
  (reportResult.value?.columns ?? []).map((column) => ({
    dataIndex: column.name,
    key: column.name,
    title: column.label || column.name,
    ellipsis: true,
    width: 160,
  })),
);

const resultRows = computed(() =>
  (reportResult.value?.rows ?? []).map((row, index) => ({
    __key: index,
    ...row,
  })),
);

function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

async function loadDatasets() {
  datasets.value = await getReportDatasetListApi({ limitSize: 500 }).catch(
    () => [] as ReportDatasetDTO[],
  );
  datasetNames.value = Object.fromEntries(
    datasets.value
      .filter((item) => item.id)
      .map((item) => [item.id as number, item.name || (item.code as string)]),
  );
}

async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, categoryId, status } = queryForm;
    // 后端只接收有值字段，空串会被当成查询条件
    const params: ReportDefPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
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

    const pageData = await getReportDefPageApi(params);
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

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 新增列表报表：抽屉内先选数据集，其余字段跟随带入 */
function openListCreate() {
  listId.value = undefined;
  listOpen.value = true;
  // 抽屉内要选数据集，先刷新一次保证新建的数据集可见
  loadDatasets();
}

/** 新增大屏报表：直接进入大屏设计页，数据在画布组件里绑定 */
function openScreenCreate() {
  screenId.value = undefined;
  screenEditorOpen.value = true;
}

/** 编辑报表：列表与大屏各走独立编辑页 */
function openEdit(row: ReportDefDTO) {
  if (row.mode === 'SCREEN') {
    screenId.value = row.id;
    screenEditorOpen.value = true;
    return;
  }
  listId.value = row.id;
  listOpen.value = true;
}

function handleListSuccess() {
  listOpen.value = false;
  loadData();
}

async function handleListSave() {
  await listRef.value?.submit();
}

function handleListCancel() {
  listOpen.value = false;
}

function handleScreenEditorSuccess() {
  screenEditorOpen.value = false;
  loadData();
}

/** 查看表格：列表报表取主数据集执行，抽屉展示结果数据 */
async function handleExecute(row: ReportDefDTO) {
  resultTitle.value = row.name ?? row.code ?? '';
  resultOpen.value = true;
  resultLoading.value = true;
  reportResult.value = undefined;
  try {
    reportResult.value = await executeReportApi({
      id: row.id as number,
      limitSize: 100,
    });
  } finally {
    resultLoading.value = false;
  }
}

/** ---------- 大屏展示（全屏） ---------- */
const screenOpen = ref(false);
const screenLoading = ref(false);
const screenTitle = ref('');
const screenConfig = ref<ReportScreenConfig>();
const screenDatasets = ref<ReportDatasetDTO[]>([]);
const screenRows = ref<Record<string, ScreenRows>>({});
const screenLoadingKeys = ref<Record<string, boolean>>({});

function closeScreen() {
  screenOpen.value = false;
  screenConfig.value = undefined;
  screenDatasets.value = [];
  screenRows.value = {};
  screenLoadingKeys.value = {};
}

/**
 * 查看大屏：画布配置取报表 view_config，组件按 datasetId 执行数据集取数
 * （后端把数据集 DSL 翻译成 SPL），与设计器所见一致。
 */
async function handleViewScreen(row: ReportDefDTO) {
  screenTitle.value = row.name ?? row.code ?? '';
  screenLoading.value = true;
  try {
    const detail = await getReportDefDetailApi(row.id as number);
    const config = parseScreenConfig(detail.viewConfig);
    const datasetIds = [
      ...new Set(
        config.components
          .map((item) => item.datasetId)
          .filter((id): id is number => typeof id === 'number'),
      ),
    ];
    screenConfig.value = config;
    screenRows.value = {};
    screenOpen.value = true;
    if (datasetIds.length === 0) {
      screenDatasets.value = [];
      return;
    }
    // 数据集元数据用于表头显示名；单个数据集执行失败只影响对应组件
    const all = await getReportDatasetListApi({ limitSize: 500 }).catch(
      () => [] as ReportDatasetDTO[],
    );
    screenDatasets.value = all.filter(
      (item) => item.id && datasetIds.includes(item.id),
    );
    screenLoadingKeys.value = Object.fromEntries(
      datasetIds.map((id) => [String(id), true]),
    );
    const entries = await Promise.all(
      datasetIds.map(async (datasetId) => {
        try {
          const result = await executeReportDatasetApi({
            id: datasetId,
            limitSize: 500,
          });
          return [String(datasetId), result.rows ?? []] as const;
        } catch {
          return [String(datasetId), [] as ScreenRows] as const;
        }
      }),
    );
    screenRows.value = Object.fromEntries(entries);
  } finally {
    screenLoading.value = false;
    screenLoadingKeys.value = {};
  }
}

onMounted(() => {
  loadCategories();
  loadDatasets();
  loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form
        class="mb-4 flex flex-wrap gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="报表编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入报表编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="报表名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="分类" name="categoryId">
          <TreeSelect
            v-model:value="queryForm.categoryId"
            allow-clear
            class="w-44"
            placeholder="请选择分类"
            :tree-data="categoryTreeOptions"
            tree-default-expand-all
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="请选择状态"
            :options="
              ENABLE_STATUS_OPTIONS.map((item) => ({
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
      <div
        class="mb-3 flex items-center justify-between border-t border-muted pt-3"
      >
        <span class="text-xs text-muted-foreground">
          报表只保存「引用哪些数据集 + 怎么展示」：列表引用一个数据集，大屏按组件引用多个数据集；查询口径在数据集里统一维护
        </span>
        <Space>
          <Button @click="router.push('/report/dataset')">数据集管理</Button>
          <Button @click="openListCreate()">新增表格</Button>
          <Button type="primary" @click="openScreenCreate()">新增大屏</Button>
        </Space>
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
        :scroll="{ x: 1450 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'categoryId'">
            {{
              categoryNameMap.get((record as ReportDefDTO).categoryId ?? -1) ??
              '-'
            }}
          </template>
          <template v-if="column.key === 'mode'">
            {{ MODE_TEXT[(record as ReportDefDTO).mode ?? 'LIST'] }}
          </template>
          <template v-if="column.key === 'datasetId'">
            <span
              v-if="
                (record as ReportDefDTO).mode === 'SCREEN' &&
                !(record as ReportDefDTO).datasetId
              "
            >
              多数据集
            </span>
            <span v-else>
              {{ datasetNames[(record as ReportDefDTO).datasetId ?? -1] ?? '-' }}
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as ReportDefDTO).status === 'ENABLE'
                  ? 'success'
                  : 'error'
              "
            >
              {{ statusText((record as ReportDefDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as ReportDefDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as ReportDefDTO)"
              >
                编辑
              </Button>
              <Button
                v-if="(record as ReportDefDTO).mode === 'SCREEN'"
                size="small"
                type="link"
                @click="handleViewScreen(record as ReportDefDTO)"
              >
                查看大屏
              </Button>
              <Button
                v-else
                size="small"
                type="link"
                @click="handleExecute(record as ReportDefDTO)"
              >
                查看表格
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 列表报表设计器：窄抽屉，只维护数据集与基础信息 -->
    <Drawer
      v-model:open="listOpen"
      placement="right"
      :title="listTitle"
      width="640px"
    >
      <ListDesigner
        v-if="listOpen"
        ref="listRef"
        :id="listId"
        @success="handleListSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!listRef?.saving" @click="handleListCancel">
            取消
          </Button>
          <Button
            :loading="!!listRef?.saving"
            type="primary"
            @click="handleListSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 大屏报表设计页：整页深色画布，顶部工具条自带保存按钮 -->
    <Drawer
      v-model:open="screenEditorOpen"
      :body-style="{ height: '100%', padding: 0 }"
      :closable="false"
      :header-style="{ display: 'none' }"
      placement="right"
      width="100%"
    >
      <ScreenEditor
        v-if="screenEditorOpen"
        :id="screenId"
        @cancel="screenEditorOpen = false"
        @success="handleScreenEditorSuccess"
      />
    </Drawer>

    <!-- 报表执行结果抽屉 -->
    <Drawer
      v-model:open="resultOpen"
      placement="right"
      :title="`报表数据：${resultTitle}`"
      width="80%"
    >
      <div v-if="reportResult" class="mb-2 text-xs text-muted-foreground">
        共 {{ reportResult.rowCount ?? 0 }} 行，耗时
        {{ reportResult.elapsedMillis ?? 0 }} ms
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
          showTotal: (total: number) => `共 ${total} 行`,
        }"
        :scroll="{ x: 900 }"
      />
      <Empty
        v-else-if="!resultLoading"
        description="暂无数据（请确认报表 DSL 已配置且数据源可用）"
      />
    </Drawer>

    <!-- 大屏全屏展示：F11 全屏后即为上墙效果 -->
    <div
      v-if="screenOpen && screenConfig"
      class="fixed inset-0 z-[1000] bg-black"
    >
      <ScreenViewer
        :config="screenConfig"
        :datasets="screenDatasets"
        :loading="screenLoading"
        :loading-keys="screenLoadingKeys"
        :rows-by-dataset="screenRows"
      />
      <div class="absolute top-4 right-4 z-10 flex items-center gap-2">
        <span class="text-xs text-[#7d94b5]">{{ screenTitle }}</span>
        <Button ghost size="small" type="primary" @click="closeScreen">
          退出大屏
        </Button>
      </div>
    </div>
  </Page>
</template>
