<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { OrderStatus, WebOption, OrderDTO, OrderPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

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
} from 'ant-design-vue';

import { getOrderPageApi, getOrderStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import OrderDetail from './detail.vue';
import OrderUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  orderNo?: string;
  memberId?: number;
  orderStatus?: OrderStatus;
}>({
  orderNo: undefined,
  memberId: undefined,
  orderStatus: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<OrderDTO[]>([]);
const total = ref(0);

/** 订单状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'orderNo', key: 'orderNo', title: '订单号', width: 180 },
  { dataIndex: 'memberName', key: 'memberName', title: '会员', width: 120 },
  { dataIndex: 'totalAmount', key: 'totalAmount', title: '总金额', width: 110 },
  { dataIndex: 'payAmount', key: 'payAmount', title: '实付金额', width: 110 },
  { dataIndex: 'orderStatus', key: 'orderStatus', title: '状态', width: 110 },
  { dataIndex: 'receiverName', key: 'receiverName', title: '收货人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof OrderUpsert>>();

/** 订单状态 → 标签颜色 */
function orderStatusColor(status?: OrderStatus) {
  switch (status) {
    case 'PAID':
      return 'processing';
    case 'SHIPPED':
      return 'blue';
    case 'COMPLETED':
      return 'success';
    case 'CANCELLED':
      return 'error';
    default:
      return 'default';
  }
}

function statusText(status?: OrderStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { orderNo, memberId, orderStatus } = queryForm;
    const params: OrderPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (orderNo) params.orderNo = orderNo;
    if (memberId !== undefined) params.memberId = memberId;
    if (orderStatus) params.orderStatus = orderStatus;
    const pageData = await getOrderPageApi(params);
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
  queryForm.orderNo = undefined;
  queryForm.memberId = undefined;
  queryForm.orderStatus = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: OrderDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: OrderDTO) {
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
  getOrderStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="订单号" name="orderNo">
          <Input
            v-model:value="queryForm.orderNo"
            allow-clear
            class="w-48"
            placeholder="请输入订单号"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="会员ID" name="memberId">
          <InputNumber
            v-model:value="queryForm.memberId"
            :min="0"
            class="w-36"
            placeholder="请输入会员ID"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="订单状态" name="orderStatus">
          <Select
            v-model:value="queryForm.orderStatus"
            allow-clear
            class="w-40"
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
        <Button type="primary" @click="openCreate">新增订单</Button>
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
          <template v-if="column.key === 'orderStatus'">
            <Tag :color="orderStatusColor(record.orderStatus)">
              {{ statusText(record.orderStatus) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as OrderDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as OrderDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="订单详情" width="720px">
      <OrderDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增订单' : '修改订单'"
      width="680px"
    >
      <OrderUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
