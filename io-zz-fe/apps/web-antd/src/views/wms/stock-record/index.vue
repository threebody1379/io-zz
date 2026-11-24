<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreSourceType,
  WmsCoreStockBizType,
  WmsCoreStockDirection,
  WmsCoreStockRecordDTO,
  WmsCoreStockRecordQuery,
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
  Tag,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreSourceTypeOptions,
  getWmsCoreStockBizTypeOptions,
  getWmsCoreStockDirectionOptions,
  getWmsCoreStockRecordPageApi,
  getWmsCoreWarehouseListApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsStockRecordDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  bizType?: WmsCoreStockBizType;
  code?: string;
  direction?: WmsCoreStockDirection;
  lpnCode?: string;
  relatedOrderNo?: string;
  sourceType?: WmsCoreSourceType;
  warehouseId?: number;
}>({
  bizType: undefined,
  code: undefined,
  direction: undefined,
  lpnCode: undefined,
  relatedOrderNo: undefined,
  sourceType: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreStockRecordDTO[]>([]);
const total = ref(0);

const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
const directionOptions = ref<{ code: string; name: string }[]>([]);
const sourceTypeOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '流水单号', width: 180 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 100 },
  { dataIndex: 'changeQty', key: 'changeQty', title: '变动数量', width: 100 },
  { dataIndex: 'skuName', key: 'skuName', title: '商品SKU', minWidth: 170 },
  { dataIndex: 'lpnCode', key: 'lpnCode', title: 'LPN', width: 160 },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '仓库 / 库位',
    width: 160,
  },
  {
    dataIndex: 'relatedOrderNo',
    key: 'relatedOrderNo',
    title: '关联单号',
    width: 170,
  },
  { dataIndex: 'sourceType', key: 'sourceType', title: '来源类型', width: 110 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 80 },
];

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function directionColor(direction?: WmsCoreStockDirection) {
  if (direction === 'IN') return 'blue';
  if (direction === 'OUT') return 'orange';
  return 'default';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreStockRecordQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.lpnCode) params.lpnCode = queryForm.lpnCode.trim();
    if (queryForm.relatedOrderNo)
      params.relatedOrderNo = queryForm.relatedOrderNo.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.bizType) params.bizType = queryForm.bizType;
    if (queryForm.direction) params.direction = queryForm.direction;
    if (queryForm.sourceType) params.sourceType = queryForm.sourceType;
    const pageData = await getWmsCoreStockRecordPageApi(params);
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
  queryForm.lpnCode = undefined;
  queryForm.relatedOrderNo = undefined;
  queryForm.warehouseId = undefined;
  queryForm.bizType = undefined;
  queryForm.direction = undefined;
  queryForm.sourceType = undefined;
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

function openDetail(row: WmsCoreStockRecordDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

onMounted(() => {
  loadData();
  getWmsCoreStockBizTypeOptions()
    .then((list) => {
      bizTypeOptions.value = list;
    })
    .catch(() => {
      bizTypeOptions.value = [];
    });
  getWmsCoreStockDirectionOptions()
    .then((list) => {
      directionOptions.value = list;
    })
    .catch(() => {
      directionOptions.value = [];
    });
  getWmsCoreSourceTypeOptions()
    .then((list) => {
      sourceTypeOptions.value = list;
    })
    .catch(() => {
      sourceTypeOptions.value = [];
    });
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
          流水为 append-only
          审计记录，数量变动请到「库存台账」中通过库存作业发起。
        </span>
      </template>
      <Form.Item label="流水单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入流水单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="LPN 编码" name="lpnCode">
        <Input
          v-model:value="queryForm.lpnCode"
          allow-clear
          class="w-40"
          placeholder="请输入 LPN 编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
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
      <Form.Item label="业务类型" name="bizType">
        <Select
          v-model:value="queryForm.bizType"
          :options="
            bizTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择类型"
        />
      </Form.Item>
      <Form.Item label="方向" name="direction">
        <Select
          v-model:value="queryForm.direction"
          :options="
            directionOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择方向"
        />
      </Form.Item>
      <Form.Item label="来源类型" name="sourceType">
        <Select
          v-model:value="queryForm.sourceType"
          :options="
            sourceTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择来源"
        />
      </Form.Item>
      <Form.Item label="关联单号" name="relatedOrderNo">
        <Input
          v-model:value="queryForm.relatedOrderNo"
          allow-clear
          class="w-40"
          placeholder="如订单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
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
        :scroll="{ x: 1600 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'bizType'">
            {{ optionText(bizTypeOptions, record.bizType) }}
          </template>
          <template v-if="column.key === 'direction'">
            <Tag :color="directionColor(record.direction)">
              {{ optionText(directionOptions, record.direction) }}
            </Tag>
          </template>
          <template v-if="column.key === 'changeQty'">{{
            fmt(record.changeQty)
          }}</template>
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-muted-foreground">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template v-if="column.key === 'warehouseName'">
            <div class="text-sm">{{ record.warehouseName || '-' }}</div>
            <div class="text-xs text-muted-foreground">
              {{ record.locationCode || record.targetLocationCode || '' }}
            </div>
          </template>
          <template v-if="column.key === 'sourceType'">
            {{ optionText(sourceTypeOptions, record.sourceType) }}
          </template>
          <template v-if="column.key === 'createTime'">{{
            formatDateTime(record.createTime)
          }}</template>
          <template v-if="column.key === 'operation'">
            <Button
              size="small"
              type="link"
              @click="openDetail(record as WmsCoreStockRecordDTO)"
              >详情</Button
            >
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="流水详情"
      width="680px"
    >
      <WmsStockRecordDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
