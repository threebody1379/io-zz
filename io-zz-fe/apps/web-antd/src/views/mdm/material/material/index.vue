<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  BrandDTO,
  EnableStatus,
  MaterialCategoryTreeNode,
  MaterialDTO,
  MaterialPageQuery,
  MaterialType,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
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
  getBrandListApi,
  getMaterialCategoryTreeApi,
  getMaterialPageApi,
  getMaterialStatusOptions,
  getMaterialTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import MaterialDetail from './detail.vue';
import MaterialUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  barcode?: string;
  brandId?: number;
  categoryId?: number;
  code?: string;
  keyword?: string;
  materialType?: MaterialType;
  status?: EnableStatus;
}>({
  barcode: undefined,
  brandId: undefined,
  categoryId: undefined,
  code: undefined,
  keyword: undefined,
  materialType: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MaterialDTO[]>([]);
const total = ref(0);

/** 物料类型 / 状态下拉选项 */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 分类树（用于分类下拉与名称反查） */
const categoryTree = ref<MaterialCategoryTreeNode[]>([]);
/** 品牌候选（物料与 SKU 共用） */
const brandOptions = ref<BrandDTO[]>([]);

interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

/** 分类树 → TreeSelect 数据结构 */
function toTreeSelectData(nodes: MaterialCategoryTreeNode[]): TreeSelectData[] {
  return nodes.map((node) => {
    const children = toTreeSelectData(node.children ?? []);
    return {
      children: children.length > 0 ? children : undefined,
      disabled: node.status === 'DISABLE',
      title: node.code ? `${node.name}（${node.code}）` : node.name,
      value: node.id,
    };
  });
}

const categoryTreeData = computed<TreeSelectData[]>(() =>
  toTreeSelectData(categoryTree.value),
);

/** 分类 ID → 名称 */
const categoryNameMap = computed(() => {
  const map = new Map<number, string>();
  const walk = (nodes: MaterialCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      map.set(node.id, node.name);
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return map;
});

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MaterialUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '物料编码', width: 170 },
  { dataIndex: 'name', key: 'name', title: '物料名称', minWidth: 180 },
  { dataIndex: 'spec', key: 'spec', title: '规格型号', width: 140 },
  { dataIndex: 'materialType', key: 'materialType', title: '物料类型', width: 100 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '所属分类', width: 160 },
  { dataIndex: 'brandName', key: 'brandName', title: '品牌', width: 120 },
  { dataIndex: 'baseUnitCode', key: 'baseUnitCode', title: '基础单位', width: 110 },
  { dataIndex: 'primaryBarcode', key: 'primaryBarcode', title: '主条码', width: 170 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

/** 物料类型 → 文本 */
function materialTypeText(type?: MaterialType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 加载分类树（分类下拉与名称反查共用，失败不影响列表） */
async function loadCategoryTree() {
  try {
    categoryTree.value = await getMaterialCategoryTreeApi({ limitSize: 2000 });
  } catch {
    categoryTree.value = [];
  }
}

/** 加载品牌候选（失败不影响列表） */
async function loadBrands() {
  try {
    brandOptions.value = (await getBrandListApi({ status: 'ENABLE', limitSize: 1000 })) ?? [];
  } catch {
    brandOptions.value = [];
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { barcode, brandId, categoryId, code, keyword, materialType, status } =
      queryForm;
    const params: MaterialPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      // 列表展示主条码
      needPrimaryBarcode: true,
    };
    if (barcode?.trim()) params.barcode = barcode.trim();
    if (brandId !== undefined) params.brandId = brandId;
    if (categoryId !== undefined) params.categoryId = categoryId;
    if (code?.trim()) params.code = code.trim();
    if (keyword?.trim()) params.keyword = keyword.trim();
    if (materialType) params.materialType = materialType;
    if (status) params.status = status;
    const pageData = await getMaterialPageApi(params);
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
  queryForm.barcode = undefined;
  queryForm.brandId = undefined;
  queryForm.categoryId = undefined;
  queryForm.code = undefined;
  queryForm.keyword = undefined;
  queryForm.materialType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: MaterialDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MaterialDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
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

onMounted(() => {
  loadData();
  loadCategoryTree();
  loadBrands();
  getMaterialTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getMaterialStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          关键字同时匹配编码 / 名称 / 规格；条码为精确反查；分类筛选为精确匹配（不含下级分类）。
        </span>
      </template>
      <Form.Item label="关键字" name="keyword">
        <Input
          v-model:value="queryForm.keyword"
          allow-clear
          class="w-56"
          placeholder="编码 / 名称 / 规格"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="物料编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-48"
          placeholder="请输入物料编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="条码" name="barcode">
        <Input
          v-model:value="queryForm.barcode"
          allow-clear
          class="w-48"
          placeholder="按条码精确反查"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="物料类型" name="materialType">
        <Select
          v-model:value="queryForm.materialType"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="所属分类" name="categoryId">
        <TreeSelect
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-56"
          :not-found-content="null"
          :tree-data="categoryTreeData"
          placeholder="请选择分类"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="品牌" name="brandId">
        <Select
          v-model:value="queryForm.brandId"
          allow-clear
          class="w-40"
          placeholder="请选择品牌"
          show-search
          :field-names="{ label: 'label', value: 'value' }"
          :options="
            brandOptions.map((item) => ({
              label: item.code ? `${item.name}（${item.code}）` : item.name,
              value: item.id,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增物料</Button>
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
        row-key="id"
        :scroll="{ x: 1460 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'spec'">
            {{ record.spec || '-' }}
          </template>
          <template v-if="column.key === 'materialType'">
            {{ materialTypeText(record.materialType) }}
          </template>
          <template v-if="column.key === 'categoryId'">
            {{
              record.categoryId === undefined || record.categoryId === null
                ? '-'
                : (categoryNameMap.get(record.categoryId) ?? '-')
            }}
          </template>
          <template v-if="column.key === 'brandName'">
            {{ record.brandName || '-' }}
          </template>
          <template v-if="column.key === 'baseUnitCode'">
            {{ record.baseUnitCode || '-' }}
          </template>
          <template v-if="column.key === 'primaryBarcode'">
            {{ record.primaryBarcode || '-' }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as MaterialDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as MaterialDTO)"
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
      title="物料详情"
      width="880px"
    >
      <MaterialDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增物料' : '修改物料'"
      width="980px"
    >
      <MaterialUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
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
