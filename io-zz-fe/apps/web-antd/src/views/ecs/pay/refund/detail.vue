<script setup lang="ts">
import type {
  PayOrderStatus,
  PayRefundDTO,
  PayRefundStatus,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import {
  getPayOrderWebOptions,
  getPayRefundDetailApi,
  getPayRefundWebOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | PayRefundDTO>(null);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const orderStatusOptions = ref<WebOption[]>([]);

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

/** 支付状态 → 标签色 */
function orderStatusColor(status?: PayOrderStatus) {
  switch (status) {
    case 'FAILED': {
      return 'error';
    }
    case 'PARTIAL_REFUNDED': {
      return 'warning';
    }
    case 'PAYING':
    case 'USER_PAYING': {
      return 'processing';
    }
    case 'REFUNDED': {
      return 'purple';
    }
    case 'SUCCESS': {
      return 'success';
    }
    default: {
      return 'default';
    }
  }
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      const [refundGroups, orderGroups] = await Promise.all([
        getPayRefundWebOptions(),
        getPayOrderWebOptions(),
      ]);
      statusOptions.value = refundGroups.statuses ?? [];
      featureOptions.value = refundGroups.features ?? [];
      orderStatusOptions.value = orderGroups.statuses ?? [];
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getPayRefundDetailApi(id as number);
    } catch {
      // 错误提示由请求层统一处理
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
      <!-- 退款信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">退款信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">退款单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.refundNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">退款状态</div>
            <div class="mt-1">
              <Tag :color="refundStatusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">支付单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.payNo || '-' }}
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
            <div class="text-xs text-muted-foreground">渠道编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.channelCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">渠道退款单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.channelRefundNo || '-' }}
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
                {{ optionText(featureOptions, feature) }}
              </Tag>
              <span v-if="!detailData.features?.length" class="text-sm">-</span>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">退款原因</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.reason || '-' }}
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

      <!-- 金额与时间 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">金额与时间</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">退款金额</div>
            <div class="mt-1 break-all text-sm">
              {{ formatMoney(detailData.refundAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">原订单金额（快照）</div>
            <div class="mt-1 break-all text-sm">
              {{ formatMoney(detailData.orderAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">退款成功时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.refundTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属组织</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.orgName || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 原支付订单 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">原支付订单</span>
        </div>
        <div v-if="detailData.payOrder" class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">支付单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.payOrder.payNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">支付状态</div>
            <div class="mt-1">
              <Tag :color="orderStatusColor(detailData.payOrder.status)">
                {{ optionText(orderStatusOptions, detailData.payOrder.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">应付金额</div>
            <div class="mt-1 break-all text-sm">
              {{ formatMoney(detailData.payOrder.amount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">实付金额</div>
            <div class="mt-1 break-all text-sm">
              {{ formatMoney(detailData.payOrder.paidAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">已退金额</div>
            <div class="mt-1 break-all text-sm">
              {{ formatMoney(detailData.payOrder.refundAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">支付时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.payOrder.payTime) }}
            </div>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">-</div>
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
    </template>
  </Spin>
</template>
