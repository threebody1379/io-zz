<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ExpressOrderDTO,
  LogisticsSupplierDTO,
  TmsExpressOrderStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, DatePicker, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getExpressOrderPageApi,
  getExpressOrderStatusOptions,
  getLogisticsSupplierListApi,
  tmsSupplierTypeName,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import ExpressOrderDetail from './detail.vue';
import ExpressOrderUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  expressOrderNo?: string;
  orderNo?: string;
  status?: TmsExpressOrderStatus;
  supplierId?: number;
  trackingNo?: string;
}>({
  expressOrderNo: undefined,
  orderNo: undefined,
  status: undefined,
  supplierId: undefined,
  trackingNo: undefined,
});

/** 发货时间范围（[起, 止]，Dayjs 对象） */
const shipTimeRange = ref<[any, any]>();

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<ExpressOrderDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);
/** 承运商下拉选项 */
const supplierOptions = ref<{ label: string; value: number }[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof ExpressOrderUpsert>>();

/** 状态 → 标签色 */
const STATUS_COLOR: Record<TmsExpressOrderStatus, string> = {
  PENDING: 'default',
  IN_TRANSIT: 'processing',
  DELIVERED: 'cyan',
  SIGNED: 'success',
  EXCEPTION: 'error',
  CANCELLED: 'default',
};

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'expressOrderNo', key: 'expressOrderNo', title: '物流单号', width: 220 },
  { dataIndex: 'trackingNo', key: 'trackingNo', title: '运单号', width: 250 },
  { dataIndex: 'supplierName', key: 'supplierName', title: '承运商', width: 200 },
  { dataIndex: 'orderNo', key: 'orderNo', title: '关联订单号', width: 230 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'quantity', key: 'quantity', title: '件数', width: 80 },
  { dataIndex: 'weight', key: 'weight', title: '重量(kg)', width: 90 },
  { dataIndex: 'freightAmount', key: 'freightAmount', title: '运费', width: 90 },
  { dataIndex: 'shipTime', key: 'shipTime', title: '发货时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 状态 → 文本 */
function statusText(status?: TmsExpressOrderStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 承运商名称（取 type 字典名称；说明只在档案详情展示） */
function supplierName(row: ExpressOrderDTO) {
  if (row.supplier?.type) {
    return tmsSupplierTypeName(row.supplier.type);
  }
  const sup = supplierOptions.value.find((item) => item.value === row.supplierId);
  return sup?.label ?? row.supplierId ?? '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { expressOrderNo, orderNo, status, supplierId, trackingNo } = queryForm;
    const params: Parameters<typeof getExpressOrderPageApi>[0] = {
      page: pager.current,
      pageSize: pager.pageSize,
      needSupplier: true,
    };
    if (expressOrderNo) params.expressOrderNo = expressOrderNo;
    if (orderNo) params.orderNo = orderNo;
    if (status) params.status = status;
    if (supplierId) params.supplierId = supplierId;
    if (trackingNo) params.trackingNo = trackingNo;
    if (shipTimeRange.value?.[0]) {
      params.shipTimeFrom = shipTimeRange.value[0].format('YYYY-MM-DDTHH:mm:ss');
    }
    if (shipTimeRange.value?.[1]) {
      params.shipTimeTo = shipTimeRange.value[1].format('YYYY-MM-DDTHH:mm:ss');
    }
    const pageData = await getExpressOrderPageApi(params);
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
  queryForm.expressOrderNo = undefined;
  queryForm.orderNo = undefined;
  queryForm.status = undefined;
  queryForm.supplierId = undefined;
  queryForm.trackingNo = undefined;
  shipTimeRange.value = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: ExpressOrderDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: ExpressOrderDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 详情内发货/状态同步后刷新列表 */
function handleDetailUpdated() {
  loadData();
}

onMounted(() => {
  loadData();
  getExpressOrderStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getLogisticsSupplierListApi({ limitSize: 200 }).then((list) => {
    const suppliers = list.filter(
      (item: LogisticsSupplierDTO) => item.id !== undefined,
    );
    supplierOptions.value = suppliers.map((item: LogisticsSupplierDTO) => ({
      label:
        suppliers.filter((e) => e.type === item.type).length > 1
          ? `${tmsSupplierTypeName(item.type)} #${item.id}`
          : tmsSupplierTypeName(item.type),
      value: item.id as number,
    }));
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="物流单号" name="expressOrderNo">
        <Input
          v-model:value="queryForm.expressOrderNo"
          allow-clear
          class="w-48"
          placeholder="请输入物流单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="运单号" name="trackingNo">
        <Input
          v-model:value="queryForm.trackingNo"
          allow-clear
          class="w-48"
          placeholder="请输入承运商运单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="关联订单号" name="orderNo">
        <Input
          v-model:value="queryForm.orderNo"
          allow-clear
          class="w-48"
          placeholder="请输入关联订单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="承运商" name="supplierId">
        <Select
          v-model:value="queryForm.supplierId"
          allow-clear
          class="w-44"
          placeholder="请选择承运商"
          :options="supplierOptions"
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
      <Form.Item label="发货时间" name="shipTime">
        <DatePicker.RangePicker
          v-model:value="shipTimeRange"
          :show-time="true"
          format="YYYY-MM-DD HH:mm:ss"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增物流单</Button>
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
        :scroll="{ x: 1570 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'supplierName'">
            {{ supplierName(record as ExpressOrderDTO) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="STATUS_COLOR[(record as ExpressOrderDTO).status as TmsExpressOrderStatus]">
              {{ statusText((record as ExpressOrderDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'shipTime'">
            {{ formatDateTime((record as ExpressOrderDTO).shipTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as ExpressOrderDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as ExpressOrderDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="物流单详情" width="640px">
      <ExpressOrderDetail :key="detailKey" :id="detailId" @updated="handleDetailUpdated" />
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增物流单' : '修改物流单'"
      width="560px"
    >
      <ExpressOrderUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
