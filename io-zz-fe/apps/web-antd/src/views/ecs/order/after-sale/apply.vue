<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AfterSaleReasonType,
  AfterSaleType,
  OrderDTO,
  WebOption,
} from '#/api';

import { onMounted, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Table,
} from 'ant-design-vue';

import {
  getAfterSaleWebOptions,
  getOrderDetailApi,
  processAfterSaleApi,
} from '#/api';

const props = defineProps<{
  open: boolean;
}>();

const emit = defineEmits<{
  /** 建单成功，父级刷新列表 */
  applied: [];
  'update:open': [boolean];
}>();

/** 手工可申请的售后类型：CANCEL 由订单取消动作自动生成，后端拒绝手工建单 */
const APPLY_TYPE_OPTIONS: WebOption[] = [
  { code: 'REFUND', name: '仅退款' },
  { code: 'RETURN_REFUND', name: '退货退款' },
  { code: 'EXCHANGE', name: '换货' },
];

interface ApplyItemRow {
  exchangeQuantity: number;
  exchangeSkuId?: number;
  key: number;
  maxQuantity: number;
  orderItemId: number;
  payAmount?: number;
  price?: number;
  productName?: string;
  quantity: number;
  refundAmount: number;
  skuId?: number;
}

const orderId = ref<number>();
const orderDetail = ref<null | OrderDTO>(null);
const rows = ref<ApplyItemRow[]>([]);
const selectedRowKeys = ref<number[]>([]);
const type = ref<AfterSaleType>('REFUND');
const reasonType = ref<AfterSaleReasonType>('OTHER');
const reason = ref<string>();
const remark = ref<string>();
const loading = ref(false);
const submitting = ref(false);
const reasonTypeOptions = ref<WebOption[]>([]);

const columns: TableColumnsType = [
  { dataIndex: 'productName', key: 'productName', title: '商品' },
  { dataIndex: 'skuId', key: 'skuId', title: 'SKU', width: 90 },
  { dataIndex: 'maxQuantity', key: 'maxQuantity', title: '可申请', width: 90 },
  { dataIndex: 'quantity', key: 'quantity', title: '申请数量', width: 120 },
  {
    dataIndex: 'refundAmount',
    key: 'refundAmount',
    title: '退款金额',
    width: 130,
  },
  {
    dataIndex: 'exchangeSkuId',
    key: 'exchangeSkuId',
    title: '换货目标SKU',
    width: 140,
  },
  {
    dataIndex: 'exchangeQuantity',
    key: 'exchangeQuantity',
    title: '换货数量',
    width: 120,
  },
];

function reset() {
  orderId.value = undefined;
  orderDetail.value = null;
  rows.value = [];
  selectedRowKeys.value = [];
  type.value = 'REFUND';
  reasonType.value = 'OTHER';
  reason.value = undefined;
  remark.value = undefined;
}

async function loadOrder() {
  if (
    !orderId.value ||
    !Number.isInteger(orderId.value) ||
    orderId.value <= 0
  ) {
    message.warning('请输入有效的订单ID');
    return;
  }
  loading.value = true;
  try {
    const detail = await getOrderDetailApi(orderId.value);
    orderDetail.value = detail;
    rows.value = (detail.items ?? []).map((item) => ({
      exchangeQuantity: item.quantity ?? 1,
      exchangeSkuId: item.skuId,
      key: item.id,
      maxQuantity: item.quantity ?? 0,
      orderItemId: item.id,
      payAmount: item.payAmount,
      price: item.price,
      productName: item.productName,
      quantity: item.quantity ?? 0,
      refundAmount: Number(item.payAmount ?? 0),
      skuId: item.skuId,
    }));
    selectedRowKeys.value = rows.value.map((row) => row.key);
  } catch {
    orderDetail.value = null;
    rows.value = [];
    selectedRowKeys.value = [];
    // 错误提示由请求层统一处理
  } finally {
    loading.value = false;
  }
}

/** 数量变化时按「行实付 × 申请数量 / 原购买数量」重算默认退款金额 */
/** InputNumber 的 change 回传 ValueType（number | string | null），统一按数值归一 */
function onQuantityChange(row: ApplyItemRow, value?: unknown) {
  const quantity = Number(value ?? 0);
  row.quantity = quantity;
  if (row.maxQuantity > 0) {
    row.refundAmount = Number(
      ((Number(row.payAmount ?? 0) * quantity) / row.maxQuantity).toFixed(2),
    );
  }
  row.exchangeQuantity = quantity;
}

function onSelectionChange(keys: (number | string)[]) {
  selectedRowKeys.value = keys.map(Number);
}

function onNumberChange(
  row: ApplyItemRow,
  field: keyof ApplyItemRow,
  value?: unknown,
) {
  (row as unknown as Record<string, unknown>)[field] = Number(value ?? 0);
}

async function submit() {
  const detail = orderDetail.value;
  const chosen = rows.value.filter((row) =>
    selectedRowKeys.value.includes(row.key),
  );
  if (!detail?.id || chosen.length === 0) {
    message.warning('请先加载订单并勾选至少一条售后明细');
    return;
  }
  const isExchange = type.value === 'EXCHANGE';
  for (const row of chosen) {
    if (row.quantity <= 0 || row.quantity > row.maxQuantity) {
      message.warning('申请数量必须大于 0 且不超过该行购买数量');
      return;
    }
    if (isExchange && (!row.exchangeSkuId || row.exchangeQuantity <= 0)) {
      message.warning('换货明细必须填写目标 SKU 与换货数量');
      return;
    }
  }

  const items = chosen.map((row) => {
    const item: Record<string, unknown> = {
      orderItemId: row.orderItemId,
      price: row.price,
      productName: row.productName,
      quantity: row.quantity,
      refundAmount: isExchange ? 0 : row.refundAmount,
      skuId: row.skuId,
    };
    if (isExchange) {
      item.exchangeQuantity = row.exchangeQuantity;
      item.exchangeSkuId = row.exchangeSkuId;
    }
    return item;
  });

  submitting.value = true;
  try {
    const result = await processAfterSaleApi({
      action: 'APPLY',
      items,
      memberId: detail.memberId,
      orderId: detail.id,
      orderNo: detail.orderNo,
      reason: reason.value,
      reasonType: reasonType.value,
      remark: remark.value,
      storeId: detail.storeId,
      type: type.value,
    });
    message.success(`售后申请已提交：${result.afterSale?.afterSaleNo ?? '-'}`);
    emit('applied');
    emit('update:open', false);
  } finally {
    submitting.value = false;
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) reset();
  },
);

onMounted(async () => {
  const groups = await getAfterSaleWebOptions();
  reasonTypeOptions.value = groups.reasonTypes ?? [];
});
</script>

<template>
  <Modal
    :open="open"
    :width="960"
    title="申请售后"
    :mask-closable="false"
    @cancel="emit('update:open', false)"
  >
    <Form layout="vertical" @submit.prevent>
      <div class="grid grid-cols-2 gap-x-4">
        <Form.Item label="订单ID">
          <div class="flex gap-2">
            <InputNumber
              v-model:value="orderId"
              :min="1"
              class="w-full"
              placeholder="输入订单ID后加载明细"
            />
            <Button :loading="loading" @click="loadOrder">加载订单</Button>
          </div>
        </Form.Item>
        <Form.Item label="关联订单号">
          <Input :value="orderDetail?.orderNo ?? '-'" readonly />
        </Form.Item>
        <Form.Item label="售后类型">
          <Select
            v-model:value="type"
            :options="
              APPLY_TYPE_OPTIONS.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="原因类型">
          <Select
            v-model:value="reasonType"
            :options="
              reasonTypeOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
        <Form.Item label="申请原因">
          <Input v-model:value="reason" allow-clear placeholder="选填" />
        </Form.Item>
        <Form.Item label="备注">
          <Input v-model:value="remark" allow-clear placeholder="选填" />
        </Form.Item>
      </div>

      <Alert
        v-if="type === 'EXCHANGE'"
        class="mb-3"
        show-icon
        type="info"
        message="换货单不发退款，审核通过会生成一张 0 元免支付换货单；确认收到退货后由「换货发货」动作发出新货。"
      />
      <Alert
        v-else-if="type === 'RETURN_REFUND'"
        class="mb-3"
        show-icon
        type="info"
        message="退货退款需先要求寄回、登记退回物流并确认收货，之后才能发起退款。"
      />

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="false"
        :row-selection="{
          selectedRowKeys,
          onChange: onSelectionChange,
        }"
        :scroll="{ x: 860 }"
        row-key="key"
        size="small"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'quantity'">
            <InputNumber
              :max="(record as ApplyItemRow).maxQuantity"
              :min="1"
              :value="(record as ApplyItemRow).quantity"
              size="small"
              @change="
                (value) => onQuantityChange(record as ApplyItemRow, value)
              "
            />
          </template>
          <template v-else-if="column.key === 'refundAmount'">
            <InputNumber
              v-if="type !== 'EXCHANGE'"
              :min="0"
              :value="(record as ApplyItemRow).refundAmount"
              size="small"
              @change="
                (value) =>
                  onNumberChange(record as ApplyItemRow, 'refundAmount', value)
              "
            />
            <span v-else>-</span>
          </template>
          <template v-else-if="column.key === 'exchangeSkuId'">
            <InputNumber
              v-if="type === 'EXCHANGE'"
              :min="1"
              :value="(record as ApplyItemRow).exchangeSkuId"
              size="small"
              @change="
                (value) =>
                  onNumberChange(record as ApplyItemRow, 'exchangeSkuId', value)
              "
            />
            <span v-else>-</span>
          </template>
          <template v-else-if="column.key === 'exchangeQuantity'">
            <InputNumber
              v-if="type === 'EXCHANGE'"
              :min="1"
              :value="(record as ApplyItemRow).exchangeQuantity"
              size="small"
              @change="
                (value) =>
                  onNumberChange(
                    record as ApplyItemRow,
                    'exchangeQuantity',
                    value,
                  )
              "
            />
            <span v-else>-</span>
          </template>
        </template>
      </Table>
    </Form>

    <template #footer>
      <Button @click="emit('update:open', false)">取消</Button>
      <Button :loading="submitting" type="primary" @click="submit">
        提交申请
      </Button>
    </template>
  </Modal>
</template>
