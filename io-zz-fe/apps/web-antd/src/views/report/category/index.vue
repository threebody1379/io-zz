<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  ReportCategoryTreeNode,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getReportCategoryStatusOptions,
  getReportCategoryTreeApi,
} from '#/api';

import CategoryDetail from './detail.vue';
import CategoryUpsert from './upsert.vue';

/** 查询表单（本地过滤：分类量不大，且树需一次性全量加载） */
const queryForm = reactive<{
  name?: string;
  status?: EnableStatus;
}>({
  name: undefined,
  status: undefined,
});

const loading = ref(false);
const records = ref<ReportCategoryTreeNode[]>([]);

/** 展开的行（默认全部展开） */
const expandedRowKeys = ref<number[]>([]);

/** 状态下拉选项 */
const statusOptions = ref<{ label: string; value: string }[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的分类 ID，undefined 表示新增 */
const upsertId = ref<number>();
/** 新增下级分类时预设的父分类 ID */
const presetParentId = ref<number>();

/** 列表列定义（树形表格，首列为分类名称） */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '分类名称', minWidth: 200 },
  { dataIndex: 'code', key: 'code', title: '分类编码', width: 160 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 220,
  },
];

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.value === status)?.label ??
    status ??
    '-'
  );
}

/** 状态 → 标签色 */
function statusColor(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 收集整棵树的所有节点 ID */
function collectIds(nodes: ReportCategoryTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: ReportCategoryTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

/** 加载分类树 */
async function loadData() {
  loading.value = true;
  try {
    records.value = await getReportCategoryTreeApi({ limitSize: 1000 });
    // 每次加载后默认展开全部节点
    expandedRowKeys.value = collectIds(records.value);
  } finally {
    loading.value = false;
  }
}

/** 本地过滤后的树（名称模糊 + 状态精确，保留含命中子节点的父节点） */
const filteredTreeData = computed<ReportCategoryTreeNode[]>(() => {
  const nameLike = queryForm.name?.trim().toLowerCase();
  const status = queryForm.status;
  const filter = (nodes: ReportCategoryTreeNode[]): ReportCategoryTreeNode[] => {
    const result: ReportCategoryTreeNode[] = [];
    for (const node of nodes) {
      const children = node.children?.length ? filter(node.children) : undefined;
      const matchName =
        !nameLike || (node.name ?? '').toLowerCase().includes(nameLike);
      const matchStatus = !status || node.status === status;
      const keep = (matchName && matchStatus) || (children && children.length > 0);
      if (keep) {
        result.push({ ...node, children });
      }
    }
    return result;
  };
  return filter(records.value);
});

/** 查询（本地过滤，无需额外请求） */
function handleSearch() {}

/** 重置 */
function handleReset() {
  queryForm.name = undefined;
  queryForm.status = undefined;
}

/** 展开/收起变化 */
function handleExpandedRowsChange(keys: readonly (number | string)[]) {
  expandedRowKeys.value = keys as number[];
}

/** 打开详情抽屉 */
function openDetail(row: ReportCategoryTreeNode) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉（顶级分类） */
function openCreate() {
  upsertId.value = undefined;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

/** 打开新增抽屉（新增下级分类） */
function openCreateChild(row: ReportCategoryTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: ReportCategoryTreeNode) {
  upsertId.value = row.id;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

/** 详情抽屉内发起修改（先关闭详情，避免抽屉叠加） */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof CategoryUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(async () => {
  const options: WebOption[] = await getReportCategoryStatusOptions();
  statusOptions.value = options.map((item) => ({
    label: item.name,
    value: item.code,
  }));
  await loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="分类名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-56"
            placeholder="请输入分类名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-40"
            placeholder="请选择状态"
            :options="statusOptions"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头说明与新增 -->
      <div class="mb-3 flex items-center justify-between border-t border-muted pt-3">
        <span class="text-xs text-muted-foreground">
          报表分类为运行时动态维护的树形数据，报表定义引用分类归属业务分组；支持多级分类
        </span>
        <Button type="primary" @click="openCreate">新增分类</Button>
      </div>

      <!-- 树形表格（不分页） -->
      <Table
        :columns="columns"
        :data-source="filteredTreeData"
        :expanded-row-keys="expandedRowKeys"
        :loading="loading"
        :pagination="false"
        row-key="id"
        size="small"
        @expanded-rows-change="handleExpandedRowsChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'priority'">
            {{ record.priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as ReportCategoryTreeNode)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openCreateChild(record as ReportCategoryTreeNode)"
              >
                新增下级
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as ReportCategoryTreeNode)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="分类详情"
      width="620px"
    >
      <CategoryDetail :id="detailId" />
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
      destroy-on-close
      placement="right"
      :title="
        upsertId === undefined
          ? presetParentId === undefined
            ? '新增分类'
            : '新增下级分类'
          : '修改分类'
      "
      width="520px"
    >
      <CategoryUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :preset-parent-id="presetParentId"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">
            取消
          </Button>
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
