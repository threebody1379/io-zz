<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  PayOrderDTO,
  PayOrderStatus,
  PayRefundDTO,
  PayRefundStatus,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, Drawer, Spin, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getPayOrderDetailApi,
  getPayOrderWebOptions,
  getPayRefundListApi,
  getPayRefundWebOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import PayRefundDetail from '../refund/detail.vue';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

/** 当前页签 */
const activeTab = ref('info');

const loading = ref(false);
const refundLoading = ref(false);
const detailData = ref<null | PayOrderDTO>(null);
/** 关联退款单（按 payOrderId 查询） */
const refunds = ref<PayRefundDTO[]>([]);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const tradeSceneOptions = ref<WebOption[]>([]);
const paySceneOptions = ref<WebOption[]>([]);
const currencyOptions = ref<WebOption[]>([]);
const orderFeatureOptions = ref<WebOption[]>([]);
const refundStatusOptions = ref<WebOption[]>([]);

/** 退款单页签标题（带笔数） */
const refundTabTitle = computed(() =>
  refunds.value.length > 0
    ? `关联退款单 (${refunds.value.length})`
    : '关联退款单',
);

/** 退款单列表列定义 */
const refundColumns: TableColumnsType = [
  { dataIndex: 'refundNo', key: 'refundNo', title: '退款单号', width: 200 },
  {
    dataIndex: 'refundAmount',
    key: 'refundAmount',
    title: '退款金额',
    width: 110,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'channelRefundNo',
    key: 'channelRefundNo',
    title: '渠道退款单号',
    width: 180,
  },
  { dataIndex: 'reason', key: 'reason', title: '退款原因', width: 160 },
  { dataIndex: 'refundTime', key: 'refundTime', title: '退款时间', width: 180 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 90,
  },
];

/** 退款单详情抽屉（在关联退款单页签内打开） */
const refundDetailOpen = ref(false);
const refundDetailId = ref<number>();
/** 退款详情组件 key：每次点击递增，强制重新挂载以重新查询 detail */
const refundDetailKey = ref(0);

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

/** 退款状态 → 标签色 */
function refundStatusColor(status?: PayRefundStatus) {
  switch (status) {
    case 'FAILED': {
      return 'error';
    }
    case 'REFUNDING': {
      return 'processing';
    }
    case 'SUCCESS': {
      return 'success';
    }
    default: {
      return 'default';
    }
  }
}

/** 打开关联退款单详情 */
function openRefundDetail(row: PayRefundDTO) {
  refundDetailId.value = row.id;
  refundDetailKey.value += 1;
  refundDetailOpen.value = true;
}

watch(
  () => props.id,
  async (id) => {
    activeTab.value = 'info';
    detailData.value = null;
    refunds.value = [];
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    refundLoading.value = true;
    try {
      const [groups, refundGroups] = await Promise.all([
        getPayOrderWebOptions(),
        getPayRefundWebOptions(),
      ]);
      statusOptions.value = groups.statuses ?? [];
      tradeSceneOptions.value = groups.tradeScenes ?? [];
      paySceneOptions.value = groups.payScenes ?? [];
      currencyOptions.value = groups.currencies ?? [];
      orderFeatureOptions.value = groups.features ?? [];
      refundStatusOptions.value = refundGroups.statuses ?? [];

      const [detail, refundList] = await Promise.all([
        getPayOrderDetailApi(id as number),
        getPayRefundListApi({ payOrderId: id as number }).catch(() => []),
      ]);
      detailData.value = detail;
      refunds.value = refundList;
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
      refundLoading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <Tabs v-if="detailData" v-model:active-key="activeTab">
      <!-- 订单信息 -->
      <Tabs.TabPane key="info" tab="订单信息">
        <!-- 支付信息 -->
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">支付信息</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">支付单号</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.payNo || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">支付状态</div>
              <div class="mt-1">
                <Tag :color="orderStatusColor(detailData.status)">
                  {{ optionText(statusOptions, detailData.status) }}
                </Tag>
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">支付标题</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.subject || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">业务单号</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.bizNo || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">业务类型</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.bizType || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">交易场景</div>
              <div class="mt-1 break-all text-sm">
                {{ optionText(tradeSceneOptions, detailData.tradeScene) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">支付场景</div>
              <div class="mt-1 break-all text-sm">
                {{ optionText(paySceneOptions, detailData.payScene) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">渠道编码</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.channelCode || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">渠道名称</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.channel?.name || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">渠道交易号</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.channelOrderNo || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">特性</div>
              <div class="mt-1 flex flex-wrap items-center gap-1">
                <Tag
                  v-for="feature in detailData.features ?? []"
                  :key="feature"
                  color="processing"
                >
                  {{ optionText(orderFeatureOptions, feature) }}
                </Tag>
                <span v-if="!detailData.features?.length" class="text-sm"
                  >-</span
                >
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">支付描述</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.body || '-' }}
              </div>
            </div>
          </div>
        </section>

        <div class="my-5 border-t border-dashed border-border"></div>

        <!-- 金额与时间 -->
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">金额与时间</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">应付金额</div>
              <div class="mt-1 break-all text-sm">
                {{ formatMoney(detailData.amount) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">实付金额</div>
              <div class="mt-1 break-all text-sm">
                {{ formatMoney(detailData.paidAmount) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">已退金额</div>
              <div class="mt-1 break-all text-sm">
                {{ formatMoney(detailData.refundAmount) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">币种</div>
              <div class="mt-1 break-all text-sm">
                {{ optionText(currencyOptions, detailData.currency) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">支付时间</div>
              <div class="mt-1 break-all text-sm">
                {{ formatDateTime(detailData.payTime) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">过期时间</div>
              <div class="mt-1 break-all text-sm">
                {{ formatDateTime(detailData.expireTime) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">关闭时间</div>
              <div class="mt-1 break-all text-sm">
                {{ formatDateTime(detailData.closeTime) }}
              </div>
            </div>
          </div>
        </section>

        <div class="my-5 border-t border-dashed border-border"></div>

        <!-- 会员与门店 -->
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">会员与门店</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">会员ID</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.memberId ?? '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">所属组织</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.orgName || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">门店ID</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.storeId ?? '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">终端号</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.terminalNo || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">收银员ID</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.cashierId ?? '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">下单客户端IP</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.clientIp || '-' }}
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">备注</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.remark || '-' }}
              </div>
            </div>
          </div>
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
              <div class="mt-1 break-all text-sm">
                {{ detailData.creator || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">创建时间</div>
              <div class="mt-1 break-all text-sm">
                {{ formatDateTime(detailData.createTime) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">修改人</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.modifier || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">修改时间</div>
              <div class="mt-1 break-all text-sm">
                {{ formatDateTime(detailData.modifyTime) }}
              </div>
            </div>
          </div>
        </section>
      </Tabs.TabPane>

      <!-- 关联退款单 -->
      <Tabs.TabPane key="refunds" :tab="refundTabTitle">
        <div
          class="mb-3 flex flex-wrap items-center gap-4 text-xs text-text-tertiary"
        >
          <span>
            累计已退金额：
            <span class="font-medium text-foreground">
              {{ formatMoney(detailData.refundAmount) }}
            </span>
          </span>
          <span>可退金额按「实付金额 - 已退金额」计算</span>
        </div>
        <Table
          :columns="refundColumns"
          :data-source="refunds"
          :loading="refundLoading"
          :pagination="false"
          :scroll="{ x: 1200 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'refundAmount'">
              {{ formatMoney(record.refundAmount) }}
            </template>
            <template v-if="column.key === 'status'">
              <Tag :color="refundStatusColor(record.status)">
                {{ optionText(refundStatusOptions, record.status) }}
              </Tag>
            </template>
            <template v-if="column.key === 'reason'">
              {{ record.reason || '-' }}
            </template>
            <template v-if="column.key === 'refundTime'">
              {{ formatDateTime(record.refundTime) }}
            </template>
            <template v-if="column.key === 'createTime'">
              {{ formatDateTime(record.createTime) }}
            </template>
            <template v-if="column.key === 'operation'">
              <Button
                size="small"
                type="link"
                @click="openRefundDetail(record as PayRefundDTO)"
              >
                详情
              </Button>
            </template>
          </template>
        </Table>
      </Tabs.TabPane>
    </Tabs>

    <Drawer
      v-model:open="refundDetailOpen"
      placement="right"
      title="退款单详情"
      width="640px"
    >
      <PayRefundDetail :key="refundDetailKey" :id="refundDetailId" />
      <template #footer>
        <Button @click="refundDetailOpen = false">关闭</Button>
      </template>
    </Drawer>
  </Spin>
</template>
