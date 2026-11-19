<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { DataNode } from 'ant-design-vue/es/tree';

import type { EnableStatus, MdmPostDTO, WebOption } from '#/api';
import type { CategoryTreeNode } from '#/api/foundation';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Col,
  Drawer,
  Form,
  Input,
  Row,
  Select,
  Space,
  Spin,
  Table,
  Tag,
  Tree,
} from 'ant-design-vue';

import {
  getMdmPostPageApi,
  getMdmPostStatusOptions,
} from '#/api';
import { getCategoryTreeApi } from '#/api/foundation';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import PostDetail from './detail.vue';
import PostUpsert from './upsert.vue';

const queryForm = reactive<{ keyword?: string; status?: EnableStatus }>({
  keyword: undefined,
  status: undefined,
});
const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<MdmPostDTO[]>([]);
const total = ref(0);
const statusOptions = ref<WebOption[]>([]);

/** ---------- 左侧岗位分类树 ---------- */
const categoryLoading = ref(false);
const categoryTree = ref<CategoryTreeNode[]>([]);
const expandedCategoryKeys = ref<number[]>([]);
/** 当前选中的分类 ID，undefined 表示显示全部岗位 */
const selectedCategoryId = ref<number>();
/** 当前选中分类名称（卡片标题与新建预设用） */
const selectedCategoryName = ref<string>();
/** 分类树 → AntD Tree 数据（显式 key/title，避免类型不匹配） */
const categoryTreeData = computed<DataNode[]>(() => {
  const convert = (nodes: CategoryTreeNode[]): DataNode[] =>
    nodes.map((node) => ({
      key: node.id,
      title: node.code ? `${node.name}（${node.code}）` : node.name,
      disabled: node.status === 'DISABLE',
      children: convert(node.children ?? []),
    }));
  return convert(categoryTree.value);
});

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const upsertOpen = ref(false);
const upsertId = ref<number>();
const presetCategoryId = ref<number>();
const upsertRef = ref<InstanceType<typeof PostUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '岗位编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '岗位名称', minWidth: 180 },
  { dataIndex: 'categoryName', key: 'categoryName', title: '岗位分类', width: 180 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 140 },
];

/** 收集整棵树的所有节点 ID（默认全部展开） */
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

/** 按 ID 查找分类名 */
function findCategoryName(nodes: CategoryTreeNode[], id: number): string | undefined {
  for (const node of nodes) {
    if (node.id === id) {
      return node.name;
    }
    if (node.children?.length) {
      const name = findCategoryName(node.children, id);
      if (name) {
        return name;
      }
    }
  }
  return undefined;
}

async function loadCategoryTree() {
  categoryLoading.value = true;
  try {
    categoryTree.value = await getCategoryTreeApi({ type: 'POST', limitSize: 2000 });
    expandedCategoryKeys.value = collectIds(categoryTree.value);
  } finally {
    categoryLoading.value = false;
  }
}

function handleCategoryExpand(keys: readonly (number | string)[]) {
  expandedCategoryKeys.value = keys.map(Number);
}

/** 点击分类树节点：按分类精确过滤岗位；取消选中则回到全部岗位 */
function handleCategorySelect(keys: (number | string)[]) {
  selectCategory(keys.length > 0 ? Number(keys[0]) : undefined);
}

async function selectCategory(id?: number) {
  selectedCategoryId.value = id;
  selectedCategoryName.value =
    id === undefined ? undefined : (findCategoryName(categoryTree.value, id) ?? '');
  pager.current = 1;
  await loadData();
}

async function loadData() {
  loading.value = true;
  try {
    const params: Record<string, unknown> = {
      page: pager.current,
      pageSize: pager.pageSize,
      sort: ['id__DESC'],
      needCategory: true,
    };
    if (queryForm.keyword?.trim()) {
      params.keyword = queryForm.keyword.trim();
    }
    if (queryForm.status) {
      params.status = queryForm.status;
    }
    if (selectedCategoryId.value !== undefined) {
      params.categoryId = selectedCategoryId.value;
    }
    const result = await getMdmPostPageApi(params as any);
    records.value = result.records;
    total.value = result.total;
  } finally {
    loading.value = false;
  }
}
function handleSearch() {
  pager.current = 1;
  loadData();
}
function handleReset() {
  queryForm.keyword = undefined;
  queryForm.status = undefined;
  handleSearch();
}
function statusText(status?: string) {
  return status ? (statusOptions.value.find((item) => item.code === status)?.name ?? status) : '-';
}
function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : status === 'DISABLE' ? 'error' : 'default';
}
function openDetail(row: MdmPostDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}
function openCreate() {
  upsertId.value = undefined;
  presetCategoryId.value = selectedCategoryId.value;
  upsertOpen.value = true;
}
function openEdit(row: MdmPostDTO) {
  upsertId.value = row.id;
  presetCategoryId.value = undefined;
  upsertOpen.value = true;
}
function goEditFromDetail() {
  if (detailId.value === undefined) return;
  detailOpen.value = false;
  upsertId.value = detailId.value;
  presetCategoryId.value = undefined;
  upsertOpen.value = true;
}
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}
function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(async () => {
  statusOptions.value = await getMdmPostStatusOptions();
  await Promise.all([loadCategoryTree(), loadData()]);
});
</script>

<template>
  <Page>
    <div class="h-full p-4">
      <Row :gutter="16">
        <!-- 左侧岗位分类树 -->
        <Col :span="6">
          <Card class="h-full" :title="selectedCategoryName ? `岗位分类 · ${selectedCategoryName}` : '岗位分类'">
            <template #extra>
              <Button
                v-if="selectedCategoryId !== undefined"
                size="small"
                type="link"
                @click="selectCategory(undefined)"
              >
                查看全部
              </Button>
            </template>
            <Spin :spinning="categoryLoading">
              <Tree
                v-if="categoryTreeData.length"
                :block-node="true"
                :expanded-keys="expandedCategoryKeys"
                :selected-keys="selectedCategoryId === undefined ? [] : [selectedCategoryId]"
                :tree-data="categoryTreeData"
                @expand="handleCategoryExpand"
                @select="handleCategorySelect"
              />
              <div v-else class="text-muted-foreground text-sm">暂无岗位分类，可在「通用 > 分类」中按 type=POST 维护</div>
            </Spin>
          </Card>
        </Col>

        <!-- 右侧岗位列表 -->
        <Col :span="18">
          <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
            <template #tip>
              <span class="text-xs text-muted-foreground">
                点击左侧分类查看该分类下岗位；未选中时显示全部岗位。
              </span>
            </template>
            <Form.Item label="关键字" name="keyword">
              <Input
                v-model:value="queryForm.keyword"
                allow-clear
                class="w-56"
                placeholder="编码 / 名称"
                @press-enter="handleSearch"
              />
            </Form.Item>
            <Form.Item label="状态" name="status">
              <Select
                v-model:value="queryForm.status"
                allow-clear
                class="w-40"
                placeholder="请选择状态"
                :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
              />
            </Form.Item>
          </QueryCard>

          <TableCard>
            <template #actions>
              <Button type="primary" @click="openCreate">新增岗位</Button>
            </template>
            <Table
              :columns="columns"
              :data-source="records"
              :loading="loading"
              :pagination="{
                current: pager.current,
                pageSize: pager.pageSize,
                showSizeChanger: true,
                showTotal: (total: number) => `共 ${total} 条`,
                total,
              }"
              :scroll="{ x: 900 }"
              row-key="id"
              @change="(pagination: any) => { pager.current = pagination.current; pager.pageSize = pagination.pageSize; loadData(); }"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'categoryName'">
                  {{ (record as MdmPostDTO).category?.name || '-' }}
                </template>
                <template v-if="column.key === 'priority'">
                  {{ record.priority ?? 0 }}
                </template>
                <template v-if="column.key === 'status'">
                  <Tag :color="statusColor(record.status)">{{ statusText(record.status) }}</Tag>
                </template>
                <template v-if="column.key === 'operation'">
                  <Space size="small">
                    <Button size="small" type="link" @click="openDetail(record as MdmPostDTO)">详情</Button>
                    <Button size="small" type="link" @click="openEdit(record as MdmPostDTO)">修改</Button>
                  </Space>
                </template>
              </template>
            </Table>
          </TableCard>
        </Col>
      </Row>
    </div>

    <Drawer v-model:open="detailOpen" title="岗位详情" width="720px">
      <PostDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Button @click="goEditFromDetail">修改</Button>
        <Button type="primary" @click="detailOpen = false">关闭</Button>
      </template>
    </Drawer>

    <Drawer v-model:open="upsertOpen" :title="upsertId ? '修改岗位' : '新增岗位'" width="720px">
      <PostUpsert
        ref="upsertRef"
        :id="upsertId"
        :preset-category-id="presetCategoryId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Button @click="upsertOpen = false">取消</Button>
        <Button type="primary" :loading="upsertRef?.saving" @click="handleUpsertSave">保存</Button>
      </template>
    </Drawer>
  </Page>
</template>
