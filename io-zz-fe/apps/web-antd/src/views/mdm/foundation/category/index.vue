<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, WebOption } from '#/api';
import type { CategoryTreeNode, CategoryType } from '#/api/foundation';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, Form, Input, Select, Space, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getCategoryStatusOptions,
  getCategoryTreeApi,
  getCategoryTypeOptions,
} from '#/api/foundation';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import CategoryDetail from './detail.vue';
import CategoryUpsert from './upsert.vue';

/** 当前分类域（通用分类按 type 隔离，切换后重新加载整棵树） */
const categoryType = ref<CategoryType>('MATERIAL');
const typeOptions = ref<WebOption[]>([]);

/** 查询表单（本地过滤：分类量不大，且树需一次性全量加载） */
const queryForm = reactive<{
  name?: string;
  status?: EnableStatus;
}>({
  name: undefined,
  status: undefined,
});

const loading = ref(false);
const records = ref<CategoryTreeNode[]>([]);

/** 展开的行（默认全部展开） */
const expandedRowKeys = ref<number[]>([]);

/** 状态下拉选项 */
const statusOptions = ref<{ label: string; value: string }[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的分类 ID，undefined 表示新增 */
const upsertId = ref<number>();
/** 新增下级分类时预设的父分类 ID */
const presetParentId = ref<number>();
const upsertRef = ref<InstanceType<typeof CategoryUpsert>>();

/** 列表列定义（树形表格，首列为分类名称） */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '分类名称', minWidth: 240 },
  { dataIndex: 'code', key: 'code', title: '分类编码', width: 160 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 220 },
];

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.value === status)?.label ?? status ?? '-'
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
function collectIds(nodes: CategoryTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: CategoryTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

/** 加载分类树（按当前分类域） */
async function loadData() {
  loading.value = true;
  try {
    records.value = await getCategoryTreeApi({
      type: categoryType.value,
      limitSize: 2000,
    });
    expandedRowKeys.value = collectIds(records.value);
  } finally {
    loading.value = false;
  }
}

/** 切换分类域：关掉抽屉并重新加载 */
watch(categoryType, () => {
  detailOpen.value = false;
  upsertOpen.value = false;
  loadData();
});

/** 本地过滤后的树（名称模糊 + 状态精确，保留含命中子节点的父节点） */
const filteredTreeData = computed<CategoryTreeNode[]>(() => {
  const nameLike = queryForm.name?.trim().toLowerCase();
  const status = queryForm.status;
  const filter = (nodes: CategoryTreeNode[]): CategoryTreeNode[] => {
    const result: CategoryTreeNode[] = [];
    for (const node of nodes) {
      const children = node.children?.length ? filter(node.children) : undefined;
      const matchName = !nameLike || (node.name ?? '').toLowerCase().includes(nameLike);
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

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: CategoryTreeNode) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

/** 打开新增抽屉（顶级分类） */
function openCreate() {
  upsertId.value = undefined;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

/** 打开新增抽屉（新增下级分类） */
function openCreateChild(row: CategoryTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: CategoryTreeNode) {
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
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(async () => {
  const [types, options]: [WebOption[], WebOption[]] = await Promise.all([
    getCategoryTypeOptions(),
    getCategoryStatusOptions(),
  ]);
  typeOptions.value = types;
  statusOptions.value = options.map((item) => ({ label: item.name, value: item.code }));
  await loadData();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          分类为树形主数据，按分类域隔离；上级分类创建后不可修改。
        </span>
      </template>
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增分类</Button>
      </template>

      <!-- 分类域页签：切换后按所属域重新加载分类树 -->
      <Tabs v-if="typeOptions.length" v-model:active-key="categoryType">
        <Tabs.TabPane
          v-for="item in typeOptions"
          :key="item.code"
          :tab="item.name"
        />
      </Tabs>

      <Table
        :columns="columns"
        :data-source="filteredTreeData"
        :expanded-row-keys="expandedRowKeys"
        :loading="loading"
        :pagination="false"
        row-key="id"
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
                @click="openDetail(record as CategoryTreeNode)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openCreateChild(record as CategoryTreeNode)"
              >
                新增下级
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as CategoryTreeNode)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="分类详情"
      width="680px"
    >
      <CategoryDetail :key="detailKey" :id="detailId" :type="categoryType" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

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
      width="640px"
    >
      <CategoryUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :type="categoryType"
        :preset-parent-id="presetParentId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">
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
