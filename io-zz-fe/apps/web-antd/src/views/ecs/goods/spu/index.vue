<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  GoodsBrandDTO,
  GoodsCategoryTreeNode,
  GoodsSpuDTO,
  GoodsSpuPageQuery,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';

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
  TreeSelect,
} from 'ant-design-vue';

import {
  getGoodsBrandListApi,
  getGoodsCategoryTreeApi,
  getGoodsSpuPageApi,
  getGoodsSpuStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import GoodsSpuDetail from './detail.vue';
import GoodsSpuUpsert from './upsert.vue';
import GoodsSkuManager from './sku-manager.vue';

/** 列表查询 */
const router = useRouter();

const queryForm = reactive<{
  brandId?: number;
  categoryId?: number;
  name?: string;
  status?: EnableStatus;
}>({
  brandId: undefined,
  categoryId: undefined,
  name: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<GoodsSpuDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const brandOptions = ref<{ label: string; value: number }[]>([]);
const categoryTree = ref<GoodsCategoryTreeNode[]>([]);

/** 树形下拉数据结构（与 AntD TreeSelect DataNode 对齐） */
interface CategoryTreeData {
  children?: CategoryTreeData[];
  title: string;
  value: number;
}

function toCategoryTreeData(nodes: GoodsCategoryTreeNode[]): CategoryTreeData[] {
  return nodes.map((node) => ({
    title: node.name,
    value: node.id,
    children: node.children?.length ? toCategoryTreeData(node.children) : undefined,
  }));
}

const categoryTreeData = computed<CategoryTreeData[]>(() =>
  toCategoryTreeData(categoryTree.value),
);

const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof GoodsSpuUpsert>>();

/** SKU 管理抽屉（未配置「商品SKU」菜单时兜底，避免跳转 404） */
const skuManagerOpen = ref(false);
const skuManagerSpuId = ref<number>();
const skuManagerSpuName = ref<string>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: 'SPU编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: 'SPU名称', minWidth: 160 },
  { dataIndex: 'categoryName', key: 'categoryName', title: '分类', width: 140 },
  { dataIndex: 'brandName', key: 'brandName', title: '品牌', width: 140 },
  { dataIndex: 'image', key: 'image', title: '主图', width: 100 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 180 },
];

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

async function loadData() {
  loading.value = true;
  try {
    const { brandId, categoryId, name, status } = queryForm;
    const params: GoodsSpuPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (brandId) params.brandId = brandId;
    if (categoryId) params.categoryId = categoryId;
    if (name) params.name = name;
    if (status) params.status = status;
    const pageData = await getGoodsSpuPageApi(params);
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
  queryForm.brandId = undefined;
  queryForm.categoryId = undefined;
  queryForm.name = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: GoodsSpuDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: GoodsSpuDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 打开某 SPU 的 SKU 管理页（带 spuId 查询参数跳转） */
/**
 * SKU 管理：优先跳转独立的「商品SKU」页面（带 spuId 预设筛选）；
 * 后端菜单未配置该页面时路由不存在（跳转会 404），此时回落为当前页抽屉管理。
 */
function openSkuManage(row: GoodsSpuDTO) {
  const hasSkuRoute = router
    .getRoutes()
    .some((route) => route.path === '/ecs/goods/sku');
  if (hasSkuRoute) {
    router.push({
      path: '/ecs/goods/sku',
      query: { spuId: String(row.id), spuName: row.name },
    });
    return;
  }
  skuManagerSpuId.value = row.id;
  skuManagerSpuName.value = row.name;
  skuManagerOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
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
  const options = await getGoodsSpuStatusOptions();
  statusOptions.value = options;
  await loadData();
  // 候选数据：分类树 + 品牌列表（失败不影响主流程）
  getGoodsCategoryTreeApi({ limitSize: 1000 })
    .then((tree) => {
      categoryTree.value = tree;
    })
    .catch(() => {});
  getGoodsBrandListApi({ status: 'ENABLE' })
    .then((list) => {
      brandOptions.value = list.map((b: GoodsBrandDTO) => ({
        label: b.name,
        value: b.id,
      }));
    })
    .catch(() => {});
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="SPU名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-48"
            placeholder="请输入SPU名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="分类" name="categoryId">
          <TreeSelect
            v-model:value="queryForm.categoryId"
            allow-clear
            class="w-48"
            :tree-data="categoryTreeData"
            placeholder="请选择分类"
            tree-default-expand-all
            tree-node-filter-prop="name"
          />
        </Form.Item>
        <Form.Item label="品牌" name="brandId">
          <Select
            v-model:value="queryForm.brandId"
            allow-clear
            class="w-40"
            placeholder="请选择品牌"
            :options="brandOptions"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增SPU</Button>
      </div>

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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'categoryName'">
            {{ (record as GoodsSpuDTO).categoryName || '-' }}
          </template>
          <template v-if="column.key === 'brandName'">
            {{ (record as GoodsSpuDTO).brandName || '-' }}
          </template>
          <template v-if="column.key === 'image'">
            <img
              v-if="(record as GoodsSpuDTO).image"
              :src="(record as GoodsSpuDTO).image"
              alt="主图"
              class="h-8 w-8 rounded border border-border object-contain"
            />
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'priority'">
            {{ (record as GoodsSpuDTO).priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as GoodsSpuDTO).status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText((record as GoodsSpuDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as GoodsSpuDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as GoodsSpuDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as GoodsSpuDTO)">修改</Button>
              <Button size="small" type="link" @click="openSkuManage(record as GoodsSpuDTO)">SKU</Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="SPU详情" width="760px">
      <GoodsSpuDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增SPU' : '修改SPU'"
      width="760px"
    >
      <GoodsSpuUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>

    <!-- SKU 管理抽屉：未配置「商品SKU」菜单时的兜底入口（避免跳转 404） -->
    <Drawer
      v-model:open="skuManagerOpen"
      destroy-on-close
      placement="right"
      :title="skuManagerSpuName ? `SKU管理 - ${skuManagerSpuName}` : 'SKU管理'"
      width="760px"
    >
      <GoodsSkuManager :spu-id="skuManagerSpuId" :spu-name="skuManagerSpuName" />
    </Drawer>
  </Page>
</template>
