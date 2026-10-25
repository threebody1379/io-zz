<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  PayChannelScene,
  PayOrderDTO,
  PayOrderPageQuery,
  PayOrderStatus,
  PayOrderTradeScene,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  InputNumber,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { getPayOrderPageApi, getPayOrderWebOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import PayOrderDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  bizNo?: string;
  channelCode?: string;
  memberId?: number;
  payNo?: string;
  payScene?: PayChannelScene;
  status?: PayOrderStatus;
  tradeScene?: PayOrderTradeScene;
}>({
  payNo: undefined,
  bizNo: undefined,
  channelCode: undefined,
  tradeScene: undefined,
  payScene: undefined,
  status: undefined,
  memberId: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<PayOrderDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const tradeSceneOptions = ref<WebOption[]>([]);
const paySceneOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'payNo', key: 'payNo', title: '支付单号', width: 190 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 170 },
  { dataIndex: 'tradeScene', key: 'tradeScene', title: '交易场景', width: 110 },
  { dataIndex: 'channelCode', key: 'channelCode', title: '渠道编码', width: 140 },
  { dataIndex: 'amount', key: 'amount', title: '应付金额', width: 110 },
  { dataIndex: 'paidAmount', key: 'paidAmount', title: '实付金额', width: 110 },
  { dataIndex: 'refundAmount', key: 'refundAmount', title: '已退金额', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

/** 字典 code → 文本 */
function optionText(options: WebOption[], code?: string) {
  if (!code) {
    return '-';
  }
  return options.find((item) => item.code === code)?.name ?? code;
}

/** 金额展示（统一两位小数，空值 -） */
function formatMoney(value?: number) {
  if (value === undefined || value === null) {
    return '-';
  }
  return Number(value).toFixed(2);
}

/** 支付状态 → 标签色 */
function orderStatusColor(status?: PayOrderStatus) {
  switch (status) {
    case 'FAILED': {
      return 'error';
    }
    case 'PARTIAL_REFUNDED': {
      return 'warning';
    }
    case 'PAYING': {
      return 'processing';
    }
    case 'REFUNDED': {
      return 'purple';
    }
    case 'SUCCESS': {
      return 'success';
    }
    case 'USER_PAYING': {
      return 'processing';
    }
    default: {
      return 'default';
    }
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { bizNo, channelCode, memberId, payNo, payScene, status, tradeScene } =
      queryForm;
    const params: PayOrderPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (payNo) params.payNo = payNo.trim();
    if (bizNo) params.bizNo = bizNo.trim();
    if (channelCode) params.channelCode = channelCode.trim();
    if (tradeScene) params.tradeScene = tradeScene;
    if (payScene) params.payScene = payScene;
    if (status) params.status = status;
    if (memberId !== undefined && memberId !== null) {
      params.memberId = memberId;
    }
    const pageData = await getPayOrderPageApi(params);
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
  queryForm.payNo = undefined;
  queryForm.bizNo = undefined;
  queryForm.channelCode = undefined;
  queryForm.tradeScene = undefined;
  queryForm.payScene = undefined;
  queryForm.status = undefined;
  queryForm.memberId = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: PayOrderDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

onMounted(async () => {
  loadData();
  const groups = await getPayOrderWebOptions();
  statusOptions.value = groups.statuses ?? [];
  tradeSceneOptions.value = groups.tradeScenes ?? [];
  paySceneOptions.value = groups.payScenes ?? [];
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="支付单号" name="payNo">
          <Input
            v-model:value="queryForm.payNo"
            allow-clear
            class="w-52"
            placeholder="请输入支付单号"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="业务单号" name="bizNo">
          <Input
            v-model:value="queryForm.bizNo"
            allow-clear
            class="w-48"
            placeholder="请输入业务单号"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="渠道编码" name="channelCode">
          <Input
            v-model:value="queryForm.channelCode"
            allow-clear
            class="w-40"
            placeholder="如 wxpay-mini"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="交易场景" name="tradeScene">
          <Select
            v-model:value="queryForm.tradeScene"
            allow-clear
            class="w-36"
            placeholder="请选择"
            :options="
              tradeSceneOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="支付场景" name="payScene">
          <Select
            v-model:value="queryForm.payScene"
            allow-clear
            class="w-40"
            placeholder="请选择"
            :options="
              paySceneOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择"
            :options="
              statusOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="会员ID" name="memberId">
          <InputNumber
            v-model:value="queryForm.memberId"
            :min="1"
            class="w-32"
            placeholder="会员ID"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'tradeScene'">
            {{ optionText(tradeSceneOptions, record.tradeScene) }}
          </template>
          <template v-if="column.key === 'channelCode'">
            {{ record.channelCode || '-' }}
          </template>
          <template v-if="column.key === 'amount'">
            {{ formatMoney(record.amount) }}
          </template>
          <template v-if="column.key === 'paidAmount'">
            {{ formatMoney(record.paidAmount) }}
          </template>
          <template v-if="column.key === 'refundAmount'">
            {{ formatMoney(record.refundAmount) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="orderStatusColor(record.status)">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Button size="small" type="link" @click="openDetail(record as PayOrderDTO)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="支付订单详情" width="880px">
      <PayOrderDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Button @click="detailOpen = false">关闭</Button>
      </template>
    </Drawer>
  </Page>
</template>
