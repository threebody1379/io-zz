<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  ReportCategoryTreeNode,
  ReportDatasetDTO,
  ReportDefDTO,
  ReportDefPageQuery,
  ReportResult,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';
import { IconifyIcon } from '@vben/icons';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
  TreeSelect,
} from 'ant-design-vue';
import html2canvas from 'html2canvas';
import { jsPDF } from 'jspdf';

import {
  ENABLE_STATUS_OPTIONS,
  exportReportAsyncApi,
  getReportCategoryTreeApi,
  getReportDatasetListApi,
  getReportDefPageApi,
} from '#/api';
import AsyncExportButton from '#/components/async-export/AsyncExportButton.vue';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import ReportViewer from '../viewer/report-viewer.vue';
import { MODE_TEXT } from './constants';
import ListDesigner from './list/upsert.vue';
import ScreenEditor from './screen/upsert.vue';
import ShareModal from '../share/share-modal.vue';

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

/** ---------- 查看表格（结果数据抽屉，渲染由 ReportViewer 内聚） ---------- */
const resultOpen = ref(false);
/** 抽屉内查看的报表 ID */
const resultReportId = ref<number>();
const resultTitle = ref('');
/** 列表报表执行结果：仅用于抽屉顶部行数/耗时提示 */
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

/** 查看表格：抽屉内由 ReportViewer 执行主数据集并渲染结果 */
function handleExecute(row: ReportDefDTO) {
  resultTitle.value = row.name ?? row.code ?? '';
  reportResult.value = undefined;
  resultReportId.value = row.id;
  resultOpen.value = true;
}

/** 列表报表执行完成：记录行数与耗时，用于抽屉顶部提示 */
function handleExecuted(result: ReportResult) {
  reportResult.value = result;
}

/**
 * 下载：把当前查看的报表提交为异步导出任务
 * @description 导出上限由服务端引擎配置决定（默认 1 万行），与表格预览的 100 行无关；
 * 提交后的提示与下载中心跳转由 AsyncExportButton 统一处理
 */
function submitExport() {
  return exportReportAsyncApi({ id: resultReportId.value });
}

/** ---------- 大屏展示（全屏，渲染由 ReportViewer 内聚） ---------- */
const screenOpen = ref(false);
/** 全屏查看的报表 ID（与编辑态的 screenId 区分） */
const viewScreenId = ref<number>();
const screenTitle = ref('');

/** ---------- 对外分享 ---------- */
const shareOpen = ref(false);
const shareReportId = ref<number>();
const shareReportName = ref('');

function openShare(row: ReportDefDTO) {
  shareReportId.value = row.id;
  shareReportName.value = row.name || row.code || '';
  shareOpen.value = true;
}

function closeScreen() {
  screenOpen.value = false;
  viewScreenId.value = undefined;
  screenTitle.value = '';
}

/** 大屏导出中：'' | 'image' | 'pdf'，避免重复点击 */
const exporting = ref<'' | 'image' | 'pdf'>('');

/**
 * 将大屏内容元素（1920×1080 设计稿，当前被等比缩小铺满容器）临时还原为 1:1，
 * 用 html2canvas 抓出高清位图；抓取完成后恢复缩放样式。
 */
async function captureScreenCanvas(): Promise<HTMLCanvasElement> {
  const el = document.querySelector<HTMLElement>('[data-screen-content]');
  if (!el) {
    throw new Error('未找到大屏内容，请确认报表已渲染');
  }
  const parent = el.parentElement;
  const prev = {
    left: el.style.left,
    top: el.style.top,
    transform: el.style.transform,
  };
  const background = parent
    ? getComputedStyle(parent).backgroundColor
    : '#0b1220';
  el.style.transform = 'scale(1)';
  el.style.left = '0px';
  el.style.top = '0px';
  try {
    return await html2canvas(el, {
      backgroundColor: background,
      height: el.offsetHeight,
      logging: false,
      scale: 1,
      useCORS: true,
      width: el.offsetWidth,
    });
  } finally {
    el.style.left = prev.left;
    el.style.top = prev.top;
    el.style.transform = prev.transform;
  }
}

function triggerDownload(href: string, fileName: string) {
  const link = document.createElement('a');
  link.download = fileName;
  link.href = href;
  link.style.display = 'none';
  document.body.append(link);
  link.click();
  link.remove();
}

async function handleExportImage() {
  if (exporting.value) {
    return;
  }
  exporting.value = 'image';
  try {
    const canvas = await captureScreenCanvas();
    await new Promise<void>((resolve) => {
      canvas.toBlob((blob) => {
        if (blob) {
          const url = URL.createObjectURL(blob);
          triggerDownload(url, `${screenTitle.value || '数据大屏'}.png`);
          setTimeout(() => URL.revokeObjectURL(url), 1000);
        }
        resolve();
      }, 'image/png');
    });
  } catch (err) {
    console.error('导出图片失败', err);
  } finally {
    exporting.value = '';
  }
}

async function handleExportPdf() {
  if (exporting.value) {
    return;
  }
  exporting.value = 'pdf';
  try {
    const canvas = await captureScreenCanvas();
    const imgData = canvas.toDataURL('image/png');
    const width = canvas.width;
    const height = canvas.height;
    const pdf = new jsPDF({
      format: [width, height],
      orientation: width >= height ? 'landscape' : 'portrait',
      unit: 'px',
    });
    pdf.addImage(imgData, 'PNG', 0, 0, width, height);
    pdf.save(`${screenTitle.value || '数据大屏'}.pdf`);
  } catch (err) {
    console.error('导出 PDF 失败', err);
  } finally {
    exporting.value = '';
  }
}

/**
 * 查看大屏：全屏容器内由 ReportViewer 解析画布配置、按 datasetId 并发取数，
 * 与设计器所见一致。
 */
function handleViewScreen(row: ReportDefDTO) {
  screenTitle.value = row.name ?? row.code ?? '';
  viewScreenId.value = row.id;
  screenOpen.value = true;
}

onMounted(() => {
  loadCategories();
  loadDatasets();
  loadData();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          报表只保存「引用哪些数据集 + 怎么展示」：列表引用一个数据集，大屏按组件引用多个数据集；查询口径在数据集里统一维护
        </span>
      </template>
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button @click="router.push('/report/dataset')">数据集管理</Button>
        <Button @click="openListCreate()">新增表格</Button>
        <Button type="primary" @click="openScreenCreate()">新增大屏</Button>
      </template>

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
              <Button
                size="small"
                type="link"
                @click="openShare(record as ReportDefDTO)"
              >
                分享
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 列表报表设计器：数据集选择 + 基础信息 + 列配置（排序/筛选/冻结/合计/条件格式） -->
    <Drawer
      v-model:open="listOpen"
      placement="right"
      :title="listTitle"
      width="min(1000px, calc(100vw - 32px))"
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

    <!-- 报表执行结果抽屉：表格渲染由 ReportViewer 内聚，页面只保留行数/耗时提示与导出入口 -->
    <Drawer
      v-model:open="resultOpen"
      placement="right"
      :title="`报表数据：${resultTitle}`"
      width="80%"
    >
      <template #extra>
        <AsyncExportButton
          :disabled="!resultReportId"
          :submit="submitExport"
          size="small"
          text="下载 Excel"
          type="primary"
        />
      </template>
      <div v-if="reportResult" class="mb-2 text-xs text-muted-foreground">
        共 {{ reportResult.rowCount ?? 0 }} 行，耗时
        {{ reportResult.elapsedMillis ?? 0 }} ms
      </div>
      <div class="h-[calc(100vh-180px)]">
        <ReportViewer
          v-if="resultOpen"
          :id="resultReportId"
          mode="LIST"
          @executed="handleExecuted"
        />
      </div>
    </Drawer>

    <!-- 大屏全屏展示：F11 全屏后即为上墙效果 -->
    <div v-if="screenOpen" class="fixed inset-0 z-[1000] bg-black">
      <ReportViewer v-if="screenOpen" :id="viewScreenId" mode="SCREEN" />
      <!-- 左侧竖排工具栏：退出 / 导出图片 / 导出 PDF（旋转 90°，避免遮挡画布内容） -->
      <div
        class="absolute left-3 top-1/2 z-10 flex -translate-y-1/2 flex-col items-center gap-2 rounded-full bg-[rgba(11,18,32,0.55)] px-1.5 py-2 backdrop-blur"
      >
        <Tooltip title="退出大屏" placement="right">
          <Button
            shape="circle"
            ghost
            size="small"
            type="primary"
            @click="closeScreen"
          >
            <template #icon>
              <IconifyIcon icon="lucide:x" />
            </template>
          </Button>
        </Tooltip>
        <Tooltip title="导出图片" placement="right">
          <Button
            shape="circle"
            ghost
            size="small"
            type="primary"
            :loading="exporting === 'image'"
            @click="handleExportImage"
          >
            <template #icon>
              <IconifyIcon icon="lucide:image-down" />
            </template>
          </Button>
        </Tooltip>
        <Tooltip title="导出 PDF" placement="right">
          <Button
            shape="circle"
            ghost
            size="small"
            type="primary"
            :loading="exporting === 'pdf'"
            @click="handleExportPdf"
          >
            <template #icon>
              <IconifyIcon icon="lucide:file-down" />
            </template>
          </Button>
        </Tooltip>
        <span
          class="my-1 text-sm text-[#dbeafe]"
          style="writing-mode: vertical-rl"
        >
          {{ screenTitle }}
        </span>
      </div>
    </div>

    <!-- 报表对外分享：配置刷新频率 / 有效期并生成短链 + 长链 -->
    <ShareModal
      v-model:open="shareOpen"
      :report-id="shareReportId!"
      :report-name="shareReportName"
    />
  </Page>
</template>
