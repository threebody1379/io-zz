<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, GoodsCategoryTreeNode } from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Image,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { getGoodsCategoryStatusOptions, getGoodsCategoryTreeApi } from '#/api';

import GoodsCategoryDetail from './detail.vue';
import GoodsCategoryUpsert from './upsert.vue';

/** 查询表单（本地过滤：分类量不大，且树需一次性全量加载） */
const queryForm = reactive<{
  name?: string;
  status?: EnableStatus;
}>({
  name: undefined,
  status: undefined,
});

const loading = ref(false);
const records = ref<GoodsCategoryTreeNode[]>([]);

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

/** 列表列定义（树形表格，首列为分类名称） */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '分类名称', minWidth: 200 },
  { dataIndex: 'code', key: 'code', title: '分类编码', width: 160 },
  { dataIndex: 'icon', key: 'icon', title: '图标', width: 100 },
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
function collectIds(nodes: GoodsCategoryTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: GoodsCategoryTreeNode[]) => {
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
    records.value = await getGoodsCategoryTreeApi({ limitSize: 1000 });
    // 每次加载后默认展开全部节点
    expandedRowKeys.value = collectIds(records.value);
  } finally {
    loading.value = false;
  }
}

/** 本地过滤后的树（名称模糊 + 状态精确，保留含命中子节点的父节点） */
const filteredTreeData = computed<GoodsCategoryTreeNode[]>(() => {
  const nameLike = queryForm.name?.trim().toLowerCase();
  const status = queryForm.status;
  const filter = (nodes: GoodsCategoryTreeNode[]): GoodsCategoryTreeNode[] => {
    const result: GoodsCategoryTreeNode[] = [];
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

/** 打开详情抽屉 */
/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: GoodsCategoryTreeNode) {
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
function openCreateChild(row: GoodsCategoryTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: GoodsCategoryTreeNode) {
  upsertId.value = row.id;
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

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof GoodsCategoryUpsert>>();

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
  // 字典优先取 /goods/category/web-options（模块内已缓存），失败自动兜底内置字典
  const options = await getGoodsCategoryStatusOptions();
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

      <!-- 表头新增 -->
      <div class="mb-3 flex justify-end">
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
          <template v-if="column.key === 'icon'">
            <Image
              v-if="record.icon"
              :src="record.icon"
              :preview="false"
              class="h-8 w-8 rounded border border-border object-contain"
            />
            <span v-else>-</span>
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
                @click="openDetail(record as GoodsCategoryTreeNode)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openCreateChild(record as GoodsCategoryTreeNode)"
              >
                新增下级
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as GoodsCategoryTreeNode)"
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
      <GoodsCategoryDetail :key="detailKey" :id="detailId" />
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
      <GoodsCategoryUpsert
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
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
