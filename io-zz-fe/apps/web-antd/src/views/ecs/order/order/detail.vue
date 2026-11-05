<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  OrderDeliveryType,
  OrderDTO,
  OrderItemDTO,
  OrderItemFulfillStatus,
  OrderPayStatus,
  OrderPaymentDTO,
  OrderStatus,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, message, Space, Spin, Table, Tag } from 'ant-design-vue';

import {
  fulfillOrderApi,
  getOrderDetailApi,
  getOrderWebOptions,
  ORDER_ITEM_FULFILL_STATUS_OPTIONS,
  ORDER_PAY_METHOD_OPTIONS,
  ORDER_PAYMENT_STATUS_OPTIONS,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{ changed: [] }>();

const detailData = ref<null | OrderDTO>(null);
const loading = ref(false);
/** 正在提交履约的明细ID（同一时刻只允许一行在途） */
const fulfillingId = ref<null | number>(null);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const payStatusOptions = ref<WebOption[]>([]);
const tradeSceneOptions = ref<WebOption[]>([]);
const currencyOptions = ref<WebOption[]>([]);
const fulfillStatusOptions = ref<WebOption[]>([]);

/** 履约方式展示文案（详情页静态展示，不走 web-options 字典） */
const DELIVERY_TYPE_TEXT: Record<string, string> = {
  EXPRESS: '快递发货',
  PICKUP: '门店自提',
  VERIFY: '到店核销',
  VIRTUAL: '虚拟发货',
};

/** 订单级履约方式展示：混合单按明细汇总，主表 deliveryType 只是聚合出的主方式 */
const deliveryTypeText = computed(() => {
  const types = [
    ...new Set(
      (detailData.value?.items ?? [])
        .map((item) => item.deliveryType)
        .filter((type): type is OrderDeliveryType => Boolean(type)),
    ),
  ];
  if (types.length > 1) {
    const labels = types.map((type) => DELIVERY_TYPE_TEXT[type] ?? type);
    return `混合履约（${labels.join(' + ')}）`;
  }
  const type = types[0];
  return type ? (DELIVERY_TYPE_TEXT[type] ?? type) : '-';
});

/** 行履约动作文案：按行级履约方式，而非商品类型 */
function fulfillActionText(item: OrderItemDTO) {
  if (item.deliveryType === 'VIRTUAL') {
    return '发放';
  }
  if (item.deliveryType === 'VERIFY') {
    return '核销';
  }
  return '发货';
}

/** 明细商品类型展示 */
const ITEM_TYPE_TEXT: Record<string, string> = {
  PHYSICAL: '实物',
  VIRTUAL: '虚拟',
};

/** 商品明细列 */
const itemColumns: TableColumnsType = [
  { dataIndex: 'productName', key: 'productName', title: '商品名称', width: 200 },
  { dataIndex: 'itemType', key: 'itemType', title: '类型', width: 80 },
  { dataIndex: 'deliveryType', key: 'deliveryType', title: '履约方式', width: 110 },
  { dataIndex: 'skuCode', key: 'skuCode', title: 'SKU 编码', width: 140 },
  { dataIndex: 'spec', key: 'spec', title: '规格', width: 160 },
  { dataIndex: 'price', key: 'price', title: '单价', width: 100 },
  { dataIndex: 'quantity', key: 'quantity', title: '数量', width: 80 },
  { dataIndex: 'amount', key: 'amount', title: '小计', width: 100 },
  { dataIndex: 'payAmount', key: 'payAmount', title: '实付', width: 100 },
  { dataIndex: 'refundAmount', key: 'refundAmount', title: '已退', width: 100 },
  {
    dataIndex: 'fulfillStatus',
    key: 'fulfillStatus',
    title: '履约状态',
    width: 100,
  },
  { dataIndex: 'operation', key: 'operation', title: '操作', width: 140, fixed: 'right' },
];

/** 收款记录列（组合支付：同一订单多行，按支付方式区分现金 / 扫码渠道） */
const paymentColumns: TableColumnsType = [
  { dataIndex: 'payNo', key: 'payNo', title: '收款单号', width: 200 },
  { dataIndex: 'payMethod', key: 'payMethod', title: '支付方式', width: 110 },
  { dataIndex: 'channelCode', key: 'channelCode', title: '渠道', width: 130 },
  { dataIndex: 'amount', key: 'amount', title: '支付金额', width: 110 },
  { dataIndex: 'refundAmount', key: 'refundAmount', title: '已退金额', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 110 },
  { dataIndex: 'payTime', key: 'payTime', title: '支付时间', width: 180 },
];

/** 待收金额 = 应付 - 已收（组合支付时用于展示还差多少） */
const waitPayAmount = computed(() =>
  Math.max(
    0,
    Number(
      (
        Number(detailData.value?.payAmount ?? 0) -
        Number(detailData.value?.paidAmount ?? 0)
      ).toFixed(2),
    ),
  ),
);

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
    case 'SHIPPED':
    case 'FULFILLING': {
      return 'blue';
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

/** 行履约状态 → 标签色 */
function itemFulfillStatusColor(status?: OrderItemFulfillStatus) {
  switch (status) {
    case 'COMPLETED': {
      return 'success';
    }
    case 'FULFILLING': {
      return 'processing';
    }
    default: {
      return 'default';
    }
  }
}

/** 是否允许履约：仅已支付 / 履约中的订单，终态订单不可操作 */
function canFulfill() {
  return ['FULFILLING', 'PAID', 'SHIPPED'].includes(detailData.value?.status ?? '');
}

/** 逐行履约：只提交本行，订单主状态由后端按所有行聚合回写 */
async function handleFulfill(item: OrderItemDTO, status: 'COMPLETED' | 'FULFILLING') {
  if (!props.id || !item.id || fulfillingId.value !== null) {
    return;
  }
  fulfillingId.value = item.id;
  try {
    await fulfillOrderApi({
      action: 'FULFILL',
      id: props.id,
      itemIds: [item.id],
      status,
    });
    message.success('履约状态已更新');
    detailData.value = await getOrderDetailApi(props.id);
    emit('changed');
  } finally {
    fulfillingId.value = null;
  }
}

/** 拼接完整收货地址 */
function fullAddress(order: OrderDTO) {
  const parts = [
    order.receiverProvince,
    order.receiverCity,
    order.receiverDistrict,
    order.receiverTown,
    order.receiverDetail,
  ].filter(Boolean);
  return parts.length > 0 ? parts.join(' ') : '-';
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      const groups = await getOrderWebOptions();
      statusOptions.value = groups.statuses ?? [];
      payStatusOptions.value = groups.payStatuses ?? [];
      tradeSceneOptions.value = groups.tradeScenes ?? [];
      currencyOptions.value = groups.currencies ?? [];
      fulfillStatusOptions.value = groups.fulfillStatuses?.length
        ? groups.fulfillStatuses
        : ORDER_ITEM_FULFILL_STATUS_OPTIONS;
      detailData.value = await getOrderDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 订单信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">订单信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">订单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orderNo || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">订单状态</div>
            <div class="mt-1">
              <Tag :color="orderStatusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">支付状态</div>
            <div class="mt-1">
              <Tag :color="payStatusColor(detailData.payStatus)">
                {{ optionText(payStatusOptions, detailData.payStatus) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">交易场景</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(tradeSceneOptions, detailData.tradeScene) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">履约方式</div>
            <div class="mt-1 break-all text-sm">{{ deliveryTypeText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">币种</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(currencyOptions, detailData.currency) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">会员ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.memberId ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">商户 / 门店</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.merchant?.name || detailData.merchant?.code || detailData.merchantId || '-' }}
              /
              {{ detailData.store?.name || detailData.store?.code || detailData.storeId || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属组织</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orgName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">特性</div>
            <div class="mt-1 flex flex-wrap items-center gap-1">
              <Tag
                v-for="feature in detailData.features ?? []"
                :key="feature"
                color="processing"
              >
                {{ feature }}
              </Tag>
              <span v-if="!detailData.features?.length" class="text-sm">-</span>
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 金额信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">金额信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">商品金额</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.itemAmount) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">运费</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.freightAmount) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优惠金额</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.discountAmount) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">订单总金额</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.totalAmount) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">应付金额</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.payAmount) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">实收金额</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.paidAmount) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">待收金额</div>
            <div class="mt-1 text-sm font-semibold text-primary">
              {{ formatMoney(waitPayAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">已退金额</div>
            <div class="mt-1 text-sm">{{ formatMoney(detailData.refundAmount) }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 收货信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">收货信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">收货人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.receiverName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">收货电话</div>
            <div class="mt-1 break-all text-sm">{{ detailData.receiverPhone || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">收货地址</div>
            <div class="mt-1 break-all text-sm">{{ fullAddress(detailData) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">买家留言</div>
            <div class="mt-1 break-all text-sm">{{ detailData.buyerRemark || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">卖家备注</div>
            <div class="mt-1 break-all text-sm">{{ detailData.sellerRemark || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
          </div>
          <div v-if="detailData.cancelReason" class="col-span-2">
            <div class="text-xs text-muted-foreground">取消原因</div>
            <div class="mt-1 break-all text-sm">{{ detailData.cancelReason }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 时间信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">时间信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">下单时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.orderTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">待支付超时</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.expireTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">支付时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.payTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发货 / 履约时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.deliveryTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">完成时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.finishTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">取消时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.cancelTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关闭时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.closeTime) }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 商品明细 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">商品明细</span>
        </div>
        <Table
          :columns="itemColumns"
          :data-source="detailData.items ?? []"
          :pagination="false"
          :scroll="{ x: 1400 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'itemType'">
              <Tag :color="(record as OrderItemDTO).itemType === 'VIRTUAL' ? 'purple' : 'blue'">
                {{ ITEM_TYPE_TEXT[(record as OrderItemDTO).itemType ?? 'PHYSICAL'] }}
              </Tag>
            </template>
            <template v-if="column.key === 'deliveryType'">
              <Tag :color="(record as OrderItemDTO).deliveryType === 'VIRTUAL' ? 'purple' : 'blue'">
                {{ DELIVERY_TYPE_TEXT[(record as OrderItemDTO).deliveryType ?? ''] ?? '-' }}
              </Tag>
            </template>
            <template v-if="column.key === 'price'">
              {{ formatMoney(record.price) }}
            </template>
            <template v-if="column.key === 'amount'">
              {{ formatMoney(record.amount) }}
            </template>
            <template v-if="column.key === 'payAmount'">
              {{ formatMoney(record.payAmount) }}
            </template>
            <template v-if="column.key === 'refundAmount'">
              {{ formatMoney(record.refundAmount) }}
            </template>
            <template v-if="column.key === 'fulfillStatus'">
              <Tag :color="itemFulfillStatusColor((record as OrderItemDTO).fulfillStatus)">
                {{
                  optionText(
                    fulfillStatusOptions,
                    (record as OrderItemDTO).fulfillStatus ?? 'PENDING',
                  )
                }}
              </Tag>
            </template>
            <template v-if="column.key === 'operation'">
              <Space v-if="canFulfill()" :size="0">
                <Button
                  v-if="
                    !(record as OrderItemDTO).fulfillStatus ||
                    (record as OrderItemDTO).fulfillStatus === 'PENDING'
                  "
                  :loading="fulfillingId === (record as OrderItemDTO).id"
                  size="small"
                  type="link"
                  @click="handleFulfill(record as OrderItemDTO, 'FULFILLING')"
                >
                  {{ fulfillActionText(record as OrderItemDTO) }}
                </Button>
                <Button
                  v-if="(record as OrderItemDTO).fulfillStatus !== 'COMPLETED'"
                  :loading="fulfillingId === (record as OrderItemDTO).id"
                  size="small"
                  type="link"
                  @click="handleFulfill(record as OrderItemDTO, 'COMPLETED')"
                >
                  完成
                </Button>
              </Space>
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 收款记录 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">收款记录</span>
        </div>
        <Table
          :columns="paymentColumns"
          :data-source="detailData.payments ?? []"
          :pagination="false"
          :scroll="{ x: 1000 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'payMethod'">
              <Tag
                :color="
                  (record as OrderPaymentDTO).payMethod === 'CASH' ? 'green' : 'blue'
                "
              >
                {{
                  optionText(
                    ORDER_PAY_METHOD_OPTIONS,
                    (record as OrderPaymentDTO).payMethod,
                  )
                }}
              </Tag>
            </template>
            <template v-if="column.key === 'channelCode'">
              {{ (record as OrderPaymentDTO).channelCode || '现金（线下）' }}
            </template>
            <template v-if="column.key === 'amount'">
              {{ formatMoney(record.amount) }}
            </template>
            <template v-if="column.key === 'refundAmount'">
              {{ formatMoney(record.refundAmount) }}
            </template>
            <template v-if="column.key === 'status'">
              {{ optionText(ORDER_PAYMENT_STATUS_OPTIONS, (record as OrderPaymentDTO).status) }}
            </template>
            <template v-if="column.key === 'payTime'">
              {{ formatDateTime(record.payTime) }}
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 系统信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
