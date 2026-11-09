<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  OrderAction,
  OrderDTO,
  OrderPageQuery,
  OrderPayStatus,
  OrderStatus,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Drawer,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getOrderPageApi,
  getOrderWebOptions,
  processOrderApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import CollectModal from './collect.vue';
import OrderDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  itemType?: string;
  memberId?: number;
  merchantId?: number;
  orderNo?: string;
  payStatus?: OrderPayStatus;
  status?: OrderStatus;
}>({
  orderNo: undefined,
  memberId: undefined,
  merchantId: undefined,
  itemType: undefined,
  status: undefined,
  payStatus: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<OrderDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const payStatusOptions = ref<WebOption[]>([]);
const itemTypeOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击递增，强制重新挂载以重新查询 detail */
const detailKey = ref(0);

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'orderNo', key: 'orderNo', title: '订单号', width: 190 },
  { dataIndex: 'memberId', key: 'memberId', title: '会员', width: 90 },
  { dataIndex: 'merchant', key: 'merchant', title: '商户 / 门店', width: 180 },
  { dataIndex: 'totalAmount', key: 'totalAmount', title: '总金额', width: 110 },
  { dataIndex: 'payAmount', key: 'payAmount', title: '应付', width: 110 },
  { dataIndex: 'paidAmount', key: 'paidAmount', title: '实收', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'payStatus', key: 'payStatus', title: '支付状态', width: 110 },
  { dataIndex: 'orderTime', key: 'orderTime', title: '下单时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 180 },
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

/** 订单状态 → 标签色 */
function orderStatusColor(status?: OrderStatus) {
  switch (status) {
    case 'CANCELLED':
    case 'CLOSED': {
      return 'error';
    }
    case 'COMPLETED': {
      return 'success';
    }
    case 'FULFILLING':
    case 'SHIPPED': {
      return 'blue';
    }
    case 'PAID':
    case 'REFUNDING': {
      return 'processing';
    }
    case 'PARTIAL_PAID': {
      return 'warning';
    }
    case 'REFUNDED': {
      return 'purple';
    }
    default: {
      return 'default';
    }
  }
}

/** 支付状态 → 标签色 */
function payStatusColor(status?: OrderPayStatus) {
  switch (status) {
    case 'PAID': {
      return 'success';
    }
    case 'PARTIAL':
    case 'PARTIAL_REFUNDED': {
      return 'warning';
    }
    case 'REFUNDED': {
      return 'purple';
    }
    default: {
      return 'default';
    }
  }
}

/**
 * 逆向售后禁止的交易终态。
 * COMPLETED 只是履约终态、不是资金终态，后端允许已完成订单发起退货 / 换货 / 仅退款。
 */
const REVERSE_FINAL_STATUS: OrderStatus[] = ['CANCELLED', 'CLOSED', 'REFUNDED'];
/** 已收款状态（可退款 / 可换货） */
const PAID_STATUS: OrderStatus[] = [
  'FULFILLING',
  'PAID',
  'REFUNDING',
  'REFUNDED',
  'SHIPPED',
  'COMPLETED',
];

function reverseBlocked(status?: OrderStatus) {
  return status ? REVERSE_FINAL_STATUS.includes(status) : true;
}

function canCancel(status?: OrderStatus) {
  return status === 'PENDING' || status === 'PARTIAL_PAID';
}

/** 有可退金额即可申请仅退款 / 退货退款 */
function canRefund(row: OrderDTO) {
  const status = row.status;
  if (!status || reverseBlocked(status) || !PAID_STATUS.includes(status)) {
    return false;
  }
  return Number(row.paidAmount ?? 0) - Number(row.refundAmount ?? 0) > 0;
}

function canExchange(row: OrderDTO) {
  return (
    !!row.status &&
    PAID_STATUS.includes(row.status) &&
    !reverseBlocked(row.status)
  );
}

/** 待支付 / 部分支付状态下可主动查单（同步支付中心状态） */
function canQuery(row: OrderDTO) {
  return canCancel(row.status);
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { orderNo, memberId, merchantId, itemType, status, payStatus } =
      queryForm;
    const params: OrderPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      needMerchant: true,
    };
    if (orderNo) params.orderNo = orderNo.trim();
    if (memberId !== undefined && memberId !== null) params.memberId = memberId;
    if (merchantId !== undefined && merchantId !== null) {
      params.merchantId = merchantId;
    }
    if (itemType) params.itemType = itemType as OrderPageQuery['itemType'];
    if (status) params.status = status;
    if (payStatus) params.payStatus = payStatus;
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
  queryForm.merchantId = undefined;
  queryForm.itemType = undefined;
  queryForm.status = undefined;
  queryForm.payStatus = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: OrderDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

// ---------------- 订单动作（查单 / 取消 / 逆向售后申请） ----------------

/** 售后原因类型（对应后端 OrderAfterSale.ReasonType） */
const REASON_TYPE_OPTIONS = [
  { label: '不想要了', value: 'NOT_WANT' },
  { label: '质量问题', value: 'QUALITY' },
  { label: '错发 / 破损', value: 'WRONG_DAMAGED' },
  { label: '尺码不符', value: 'SIZE' },
  { label: '物流问题', value: 'LOGISTICS' },
  { label: '其它', value: 'OTHER' },
];

/** 收款弹窗（现金 / 扫码组合收款，独立组件承载） */
const collectOpen = ref(false);
const collectOrder = ref<null | OrderDTO>(null);

function openCollect(row: OrderDTO) {
  collectOrder.value = row;
  collectOpen.value = true;
}

type ActionType = 'CANCEL' | 'EXCHANGE' | 'QUERY' | 'REFUND' | 'RETURN';

const actionOpen = ref(false);
const actionType = ref<ActionType>('CANCEL');
const actionRow = ref<OrderDTO>();
const actionLoading = ref(false);
const actionForm = reactive<{
  reason?: string;
  reasonType?: string;
  refundAmount?: number;
}>({});

const actionTitle = computed(() => {
  const titles: Record<ActionType, string> = {
    CANCEL: '取消订单',
    QUERY: '主动查单',
    REFUND: '申请仅退款',
    RETURN: '申请退货退款',
    EXCHANGE: '申请换货',
  };
  return titles[actionType.value];
});

/** 可退金额 = 实收 - 已退 */
const refundableAmount = computed(() => {
  const row = actionRow.value;
  if (!row) {
    return 0;
  }
  return Math.max(
    0,
    Number((Number(row.paidAmount ?? 0) - Number(row.refundAmount ?? 0)).toFixed(2)),
  );
});

function openAction(type: ActionType, row: OrderDTO) {
  actionRow.value = row;
  actionType.value = type;
  actionForm.reason = undefined;
  actionForm.reasonType = 'NOT_WANT';
  actionForm.refundAmount = refundableAmount.value;
  actionOpen.value = true;
}

async function submitAction() {
  const row = actionRow.value;
  if (!row?.id) {
    return;
  }
  const params: Record<string, unknown> = {};
  if (actionType.value === 'CANCEL') {
    params.reason = actionForm.reason;
  } else if (actionType.value === 'REFUND' || actionType.value === 'RETURN') {
    if (!actionForm.refundAmount || actionForm.refundAmount <= 0) {
      message.warning('退款金额必须大于 0');
      return;
    }
    params.refundAmount = actionForm.refundAmount;
    params.reason = actionForm.reason;
  }
  if (actionType.value !== 'QUERY') {
    params.reasonType = actionForm.reasonType;
  }

  actionLoading.value = true;
  try {
    const result = await processOrderApi({
      action: actionType.value as OrderAction,
      ...(row.id ? { id: row.id } : {}),
      ...params,
    });
    if (actionType.value === 'QUERY') {
      message.success('查单成功，已同步支付状态');
    } else {
      const afterSaleNo = String(result.data?.afterSaleNo ?? '-');
      const exchange =
        actionType.value === 'EXCHANGE'
          ? `，换货单 ${String(result.data?.exchangeOrderNo ?? '-')}`
          : '';
      message.success(
        `售后单已生成：${afterSaleNo}${exchange}；请到「售后单」页完成审核与实际退款`,
      );
    }
    actionOpen.value = false;
    loadData();
  } finally {
    actionLoading.value = false;
  }
}

onMounted(async () => {
  loadData();
  const groups = await getOrderWebOptions();
  statusOptions.value = groups.statuses ?? [];
  payStatusOptions.value = groups.payStatuses ?? [];
  itemTypeOptions.value = groups.itemTypes ?? [];
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="订单号" name="orderNo">
        <Input
          v-model:value="queryForm.orderNo"
          allow-clear
          class="w-52"
          placeholder="请输入订单号"
          @press-enter="handleSearch"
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
      <Form.Item label="商户ID" name="merchantId">
        <InputNumber
          v-model:value="queryForm.merchantId"
          :min="1"
          class="w-32"
          placeholder="商户ID"
        />
      </Form.Item>
      <Form.Item label="商品类型" name="itemType">
        <Select
          v-model:value="queryForm.itemType"
          allow-clear
          class="w-36"
          placeholder="请选择"
          :options="
            itemTypeOptions.map((item) => ({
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
      <Form.Item label="支付状态" name="payStatus">
        <Select
          v-model:value="queryForm.payStatus"
          allow-clear
          class="w-36"
          placeholder="请选择"
          :options="
            payStatusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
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
        :scroll="{ x: 1360 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'memberId'">
            {{ record.memberId ?? '-' }}
          </template>
          <template v-if="column.key === 'merchant'">
            {{ record.merchant?.name || record.merchant?.code || record.merchantId || '-' }}
            <span v-if="record.store?.name || record.storeId" class="text-xs text-muted-foreground">
              / {{ record.store?.name || record.store?.code || record.storeId }}
            </span>
          </template>
          <template v-if="column.key === 'totalAmount'">
            {{ formatMoney(record.totalAmount) }}
          </template>
          <template v-if="column.key === 'payAmount'">
            {{ formatMoney(record.payAmount) }}
          </template>
          <template v-if="column.key === 'paidAmount'">
            {{ formatMoney(record.paidAmount) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="orderStatusColor(record.status)">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'payStatus'">
            <Tag :color="payStatusColor(record.payStatus)">
              {{ optionText(payStatusOptions, record.payStatus) }}
            </Tag>
          </template>
          <template v-if="column.key === 'orderTime'">
            {{ formatDateTime(record.orderTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space :size="0" wrap>
              <Button size="small" type="link" @click="openDetail(record as OrderDTO)">
                详情
              </Button>
              <Button
                v-if="canCancel((record as OrderDTO).status)"
                size="small"
                type="link"
                @click="openAction('CANCEL', record as OrderDTO)"
              >
                取消
              </Button>
              <Button
                v-if="canCancel((record as OrderDTO).status)"
                size="small"
                type="link"
                @click="openCollect(record as OrderDTO)"
              >
                收款
              </Button>
              <Button
                v-if="canQuery(record as OrderDTO)"
                size="small"
                type="link"
                @click="openAction('QUERY', record as OrderDTO)"
              >
                查单
              </Button>
              <Button
                v-if="canRefund(record as OrderDTO)"
                size="small"
                type="link"
                @click="openAction('REFUND', record as OrderDTO)"
              >
                仅退款
              </Button>
              <Button
                v-if="canRefund(record as OrderDTO)"
                size="small"
                type="link"
                @click="openAction('RETURN', record as OrderDTO)"
              >
                退货
              </Button>
              <Button
                v-if="canExchange(record as OrderDTO)"
                size="small"
                type="link"
                @click="openAction('EXCHANGE', record as OrderDTO)"
              >
                换货
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="订单详情"
      width="880px"
    >
      <OrderDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Button @click="detailOpen = false">关闭</Button>
      </template>
    </Drawer>

    <!-- 收款：同一订单支持现金 + 扫码等多种方式组合收款 -->
    <CollectModal
      v-model:open="collectOpen"
      :order="collectOrder"
      @paid="loadData"
    />

    <Modal
      v-model:open="actionOpen"
      :confirm-loading="actionLoading"
      :mask-closable="false"
      :title="actionTitle"
      ok-text="确定"
      cancel-text="取消"
      @ok="submitAction"
    >
      <Form class="mt-2" layout="vertical">
        <template v-if="actionType === 'CANCEL'">
          <Form.Item label="取消原因">
            <Input.TextArea
              v-model:value="actionForm.reason"
              :rows="3"
              placeholder="选填，默认记为「用户取消」"
            />
          </Form.Item>
          <Alert
            type="info"
            show-icon
            message="取消将生成一条「取消订单」售后单（待审核），订单即时置为已取消；已付定金的退款由售后单审核后发起。"
          />
        </template>

        <template v-else-if="actionType === 'REFUND' || actionType === 'RETURN'">
          <Form.Item label="申请退款金额" required>
            <InputNumber
              v-model:value="actionForm.refundAmount"
              :min="0.01"
              :max="refundableAmount"
              :precision="2"
              class="w-full"
              placeholder="请输入退款金额"
            />
          </Form.Item>
          <Form.Item label="原因类型">
            <Select
              v-model:value="actionForm.reasonType"
              :options="REASON_TYPE_OPTIONS"
            />
          </Form.Item>
          <Form.Item label="申请原因">
            <Input v-model:value="actionForm.reason" placeholder="选填" />
          </Form.Item>
          <div class="text-xs text-muted-foreground">
            可退金额：{{ formatMoney(refundableAmount) }} 元（实收 - 已退）
          </div>
          <Alert
            type="info"
            show-icon
            :message="
              actionType === 'RETURN'
                ? '将生成「退货退款」售后单，订单置为退款中；审核、要求寄回、确认收货与实际退款请到「售后单」页完成。'
                : '将生成「仅退款」售后单，订单置为退款中；审核与实际退款请到「售后单」页完成，本操作不会直接出款。'
            "
          />
        </template>

        <template v-else-if="actionType === 'EXCHANGE'">
          <Form.Item label="原因类型">
            <Select
              v-model:value="actionForm.reasonType"
              :options="REASON_TYPE_OPTIONS"
            />
          </Form.Item>
          <Form.Item label="申请原因">
            <Input v-model:value="actionForm.reason" placeholder="选填" />
          </Form.Item>
          <Alert
            type="info"
            show-icon
            message="将生成「换货」售后单，并同时生成一张 0 元免支付换货单；审核、要求寄回、确认收货与换货发货请到「售后单」页完成。"
          />
        </template>

        <template v-else-if="actionType === 'QUERY'">
          <Alert
            type="info"
            show-icon
            message="主动向支付中心同步该订单的支付状态并回写（用于回调丢失 / 事件延迟场景）。"
          />
        </template>
      </Form>
    </Modal>
  </Page>
</template>
