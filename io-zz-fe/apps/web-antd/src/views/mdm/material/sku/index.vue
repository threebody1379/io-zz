<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  BrandDTO,
  EnableStatus,
  MaterialDTO,
  MaterialType,
  SkuCategoryTreeNode,
  SkuDTO,
  SkuPageQuery,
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
  getMaterialListApi,
  getSkuCategoryTreeApi,
  getSkuMaterialTypeOptions,
  getSkuPageApi,
  getSkuStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import SkuDetail from './detail.vue';
import SkuUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  barcode?: string;
  brandId?: number;
  categoryId?: number;
  code?: string;
  keyword?: string;
  materialId?: number;
  materialType?: MaterialType;
  status?: EnableStatus;
}>({
  barcode: undefined,
  brandId: undefined,
  categoryId: undefined,
  code: undefined,
  keyword: undefined,
  materialId: undefined,
  materialType: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<SkuDTO[]>([]);
const total = ref(0);

/** 物料候选 / 状态字典 */
const materials = ref<MaterialDTO[]>([]);
const categories = ref<SkuCategoryTreeNode[]>([]);
const brandOptions = ref<BrandDTO[]>([]);
const statusOptions = ref<WebOption[]>([]);
const materialTypeOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof SkuUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: 'SKU编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: 'SKU名称', width: 160 },
  { dataIndex: 'materialName', key: 'materialName', title: '所属物料', width: 180 },
  { dataIndex: 'materialType', key: 'materialType', title: '物料类型', width: 110 },
  { dataIndex: 'categoryName', key: 'categoryName', title: 'SKU分类', width: 140 },
  { dataIndex: 'brandName', key: 'brandName', title: '品牌', width: 120 },
  { dataIndex: 'image', key: 'image', title: '主图', width: 80 },
  { dataIndex: 'price', key: 'price', title: '推荐售价', width: 110 },
  { dataIndex: 'spec', key: 'spec', title: '销售规格', width: 140 },
  { dataIndex: 'barcode', key: 'barcode', title: 'SKU条码', width: 150 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

/** 物料展示名：编码 + 名称 */
function materialLabel(item: MaterialDTO) {
  return item.code ? `${item.code} ${item.name}` : item.name;
}

interface CategorySelectNode {
  children?: CategorySelectNode[];
  disabled?: boolean;
  title: string;
  value: number;
}

const categoryTreeData = computed<CategorySelectNode[]>(() => {
  const convert = (nodes: SkuCategoryTreeNode[]): CategorySelectNode[] =>
    nodes.map((node) => ({
      title: node.code ? `${node.name}（${node.code}）` : node.name,
      value: node.id,
      disabled: node.status === 'DISABLE',
      children: node.children?.length ? convert(node.children) : undefined,
    }));
  return convert(categories.value);
});

/** 物料反查：详情加载失败时回退到 SKU 上的 materialId */
function materialText(record: SkuDTO) {
  return record.materialName || (record.materialId ? `物料ID ${record.materialId}` : '-');
}

function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

function materialTypeText(type?: MaterialType) {
  return (
    materialTypeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { barcode, brandId, categoryId, code, keyword, materialId, materialType, status } =
      queryForm;
    const params: SkuPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (barcode?.trim()) params.barcode = barcode.trim();
    if (brandId !== undefined) params.brandId = brandId;
    if (categoryId !== undefined) params.categoryId = categoryId;
    if (code?.trim()) params.code = code.trim();
    if (keyword?.trim()) params.keyword = keyword.trim();
    if (materialId !== undefined) params.materialId = materialId;
    if (materialType) params.materialType = materialType;
    if (status) params.status = status;
    const pageData = await getSkuPageApi(params);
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
  queryForm.materialId = undefined;
  queryForm.materialType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: SkuDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: SkuDTO) {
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

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getSkuStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getSkuMaterialTypeOptions().then((options) => {
    materialTypeOptions.value = options;
  });
  getMaterialListApi({ status: 'ENABLE', limitSize: 1000 })
    .then((list) => {
      materials.value = list ?? [];
    })
    .catch(() => {
      materials.value = [];
    });
  getSkuCategoryTreeApi({ limitSize: 2000 })
    .then((tree) => {
      categories.value = tree ?? [];
    })
    .catch(() => {
      categories.value = [];
    });
  getBrandListApi({ status: 'ENABLE', limitSize: 1000 })
    .then((list) => {
      brandOptions.value = list ?? [];
    })
    .catch(() => {
      brandOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          一个物料可关联多个 SKU；SKU 继承物料的基础计量单位，独立维护编码、条码与状态。
        </span>
      </template>
      <Form.Item label="SKU编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-40"
          placeholder="请输入SKU编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="关键字" name="keyword">
        <Input
          v-model:value="queryForm.keyword"
          allow-clear
          class="w-48"
          placeholder="编码 / 名称 / 规格"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="所属物料" name="materialId">
        <Select
          v-model:value="queryForm.materialId"
          allow-clear
          class="w-56"
          placeholder="请选择物料"
          show-search
          :field-names="{ label: 'label', value: 'value' }"
          :options="
            materials.map((item) => ({
              label: materialLabel(item),
              value: item.id,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="物料类型" name="materialType">
        <Select
          v-model:value="queryForm.materialType"
          allow-clear
          class="w-32"
          placeholder="请选择类型"
          :options="
            materialTypeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="SKU分类" name="categoryId">
        <TreeSelect
          v-model:value="queryForm.categoryId"
          allow-clear
          class="w-48"
          placeholder="请选择SKU分类"
          tree-default-expand-all
          :tree-data="categoryTreeData"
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
      <Form.Item label="SKU条码" name="barcode">
        <Input
          v-model:value="queryForm.barcode"
          allow-clear
          class="w-44"
          placeholder="请输入SKU条码"
          @press-enter="handleSearch"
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
        <Button type="primary" @click="openCreate">新增SKU</Button>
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
        :scroll="{ x: 1850 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'name'">
            {{ record.name || '-' }}
          </template>
          <template v-if="column.key === 'materialName'">
            {{ materialText(record as SkuDTO) }}
          </template>
          <template v-if="column.key === 'materialType'">
            {{ materialTypeText(record.materialType) }}
          </template>
          <template v-if="column.key === 'categoryName'">
            {{ record.categoryName || '-' }}
          </template>
          <template v-if="column.key === 'brandName'">
            {{ record.brandName || '-' }}
          </template>
          <template v-if="column.key === 'image'">
            <a v-if="record.image" :href="record.image" target="_blank" class="text-primary">查看</a>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'price'">
            {{ record.price !== undefined && record.price !== null ? `¥${record.price}` : '-' }}
          </template>
          <template v-if="column.key === 'spec'">
            {{ record.spec || '-' }}
          </template>
          <template v-if="column.key === 'barcode'">
            {{ record.barcode || '-' }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'creator'">
            {{ record.creator || '-' }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as SkuDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as SkuDTO)">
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
      title="SKU详情"
      width="620px"
    >
      <SkuDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增SKU' : '修改SKU'"
      width="520px"
    >
      <SkuUpsert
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
