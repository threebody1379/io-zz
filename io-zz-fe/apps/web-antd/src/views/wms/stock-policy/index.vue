<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreStockPolicyDTO,
  WmsCoreStockPolicyQuery,
  WmsCoreWarehouseDTO,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreStockPolicyPageApi,
  getWmsCoreWarehouseListApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsStockPolicyDetail from './detail.vue';
import WmsStockPolicyUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  skuCode?: string;
  skuNameLike?: string;
  warehouseId?: number;
}>({
  skuCode: undefined,
  skuNameLike: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreStockPolicyDTO[]>([]);
const total = ref(0);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsStockPolicyUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '仓库',
    width: 150,
  },
  { dataIndex: 'skuName', key: 'skuName', title: '商品SKU', minWidth: 200 },
  {
    dataIndex: 'safetyStock',
    key: 'safetyStock',
    title: '安全库存',
    width: 110,
  },
  { dataIndex: 'remark', key: 'remark', title: '备注', width: 180 },
  { dataIndex: 'modifier', key: 'modifier', title: '修改人', width: 110 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 140 },
];

function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreStockPolicyQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.skuCode) params.skuCode = queryForm.skuCode.trim();
    if (queryForm.skuNameLike)
      params.skuNameLike = queryForm.skuNameLike.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    const pageData = await getWmsCoreStockPolicyPageApi(params);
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
  queryForm.skuCode = undefined;
  queryForm.skuNameLike = undefined;
  queryForm.warehouseId = undefined;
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

function openDetail(row: WmsCoreStockPolicyDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsCoreStockPolicyDTO) {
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
  getWmsCoreWarehouseListApi({ limitSize: 200 })
    .then((list) => {
      warehouseOptions.value = (list ?? []).map(
        (item: WmsCoreWarehouseDTO) => ({
          label: item.name || item.code || String(item.id),
          value: item.id,
        }),
      );
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          策略只维护安全库存阈值；库存数量以 LPN 为唯一真源，仓库与 SKU
          组合创建后不可修改。
        </span>
      </template>
      <Form.Item label="仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="SKU编码" name="skuCode">
        <Input
          v-model:value="queryForm.skuCode"
          allow-clear
          class="w-40"
          placeholder="精确匹配 SKU编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="SKU名称" name="skuNameLike">
        <Input
          v-model:value="queryForm.skuNameLike"
          allow-clear
          class="w-44"
          placeholder="模糊匹配 SKU名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增策略</Button>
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
        :scroll="{ x: 1150 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-muted-foreground">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template v-if="column.key === 'safetyStock'">{{
            fmt(record.safetyStock)
          }}</template>
          <template v-if="column.key === 'modifyTime'">{{
            formatDateTime(record.modifyTime)
          }}</template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsCoreStockPolicyDTO)"
                >详情</Button
              >
              <Button
                size="small"
                type="link"
                @click="openEdit(record as WmsCoreStockPolicyDTO)"
                >修改</Button
              >
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="策略详情"
      width="560px"
    >
      <WmsStockPolicyDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增策略' : '修改策略'"
      width="520px"
    >
      <WmsStockPolicyUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false"
            >取消</Button
          >
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
            >保存</Button
          >
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
