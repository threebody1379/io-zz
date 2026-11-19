<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  CustomerCategoryTreeNode,
  CustomerDTO,
  CustomerPageQuery,
  CustomerType,
  EnableStatus,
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
  getCustomerCategoryTreeApi,
  getCustomerPageApi,
  getCustomerStatusOptions,
  getCustomerTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import CustomerDetail from './detail.vue';
import CustomerUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  categoryId?: number;
  code?: string;
  customerType?: CustomerType;
  keyword?: string;
  status?: EnableStatus;
}>({
  categoryId: undefined,
  code: undefined,
  customerType: undefined,
  keyword: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<CustomerDTO[]>([]);
const total = ref(0);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 分类树（用于分类下拉与名称反查） */
const categoryTree = ref<CustomerCategoryTreeNode[]>([]);

interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

function toTreeSelectData(nodes: CustomerCategoryTreeNode[]): TreeSelectData[] {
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
  const walk = (nodes: CustomerCategoryTreeNode[]) => {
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
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof CustomerUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '客户编码', width: 170 },
  { dataIndex: 'name', key: 'name', title: '客户名称', minWidth: 180 },
  { dataIndex: 'shortName', key: 'shortName', title: '简称', width: 130 },
  { dataIndex: 'customerType', key: 'customerType', title: '类型', width: 110 },
  { dataIndex: 'categoryId', key: 'categoryId', title: '分类', width: 150 },
  { dataIndex: 'taxNo', key: 'taxNo', title: '税号', width: 200 },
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

function customerTypeText(type?: CustomerType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 加载分类树（失败不影响列表） */
async function loadCategoryTree() {
  try {
    categoryTree.value = await getCustomerCategoryTreeApi({ limitSize: 2000 });
  } catch {
    categoryTree.value = [];
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { categoryId, code, customerType, keyword, status } = queryForm;
    const params: CustomerPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (categoryId !== undefined) params.categoryId = categoryId;
    if (code?.trim()) params.code = code.trim();
    if (keyword?.trim()) params.keyword = keyword.trim();
    if (status) params.status = status;
    if (customerType) params.customerType = customerType;
    const pageData = await getCustomerPageApi(params);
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
  queryForm.categoryId = undefined;
  queryForm.code = undefined;
  queryForm.customerType = undefined;
  queryForm.keyword = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: CustomerDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: CustomerDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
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

onMounted(() => {
  loadData();
  loadCategoryTree();
  getCustomerTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getCustomerStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          关键字同时匹配编码 / 名称 / 简称；分类筛选为精确匹配（不含下级分类）。
        </span>
      </template>
      <Form.Item label="关键字" name="keyword">
        <Input
          v-model:value="queryForm.keyword"
          allow-clear
          class="w-56"
          placeholder="编码 / 名称 / 简称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="客户编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-48"
          placeholder="请输入客户编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="客户类型" name="customerType">
        <Select
          v-model:value="queryForm.customerType"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增客户</Button>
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
        :scroll="{ x: 1380 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'shortName'">
            {{ record.shortName || '-' }}
          </template>
          <template v-if="column.key === 'customerType'">
            {{ customerTypeText(record.customerType) }}
          </template>
          <template v-if="column.key === 'categoryId'">
            {{
              record.categoryId === undefined || record.categoryId === null
                ? '-'
                : (categoryNameMap.get(record.categoryId) ?? '-')
            }}
          </template>
          <template v-if="column.key === 'taxNo'">
            {{ record.taxNo || '-' }}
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
              <Button size="small" type="link" @click="openDetail(record as CustomerDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as CustomerDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="客户详情"
      width="880px"
    >
      <CustomerDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增客户' : '修改客户'"
      width="980px"
    >
      <CustomerUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
