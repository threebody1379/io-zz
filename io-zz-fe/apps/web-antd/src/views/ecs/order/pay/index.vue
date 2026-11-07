<script setup lang="ts">
import type { OrderDTO } from '#/api';

import { computed, onMounted, onUnmounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import { Alert, Button, Card, message, Space, Spin } from 'ant-design-vue';

import { getOrderDetailApi, getOrderListApi } from '#/api';

import CollectModal from '../order/collect.vue';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const order = ref<null | OrderDTO>(null);
/** 收款弹窗（下单成功后自动打开，付清后自动回下单页） */
const collectOpen = ref(false);

const orderId = computed(() => {
  const raw = route.query.id;
  const id = Number(Array.isArray(raw) ? raw[0] : raw);
  return Number.isFinite(id) && id > 0 ? id : undefined;
});

const orderNo = computed(() => {
  const raw = route.query.orderNo;
  const value = Array.isArray(raw) ? raw[0] : raw;
  return value ? String(value) : undefined;
});

const payAmount = computed(() => Number(order.value?.payAmount ?? 0));
const paidAmount = computed(() => Number(order.value?.paidAmount ?? 0));

/** 待收 = 应付 - 已收（与后端同口径） */
const waitPay = computed(() =>
  Math.max(0, Number((payAmount.value - paidAmount.value).toFixed(2))),
);

function formatMoney(value?: number) {
  return Number(value ?? 0).toFixed(2);
}

/** 只刷新订单摘要，不改动收款弹窗开合状态（避免与付清后的自动跳转打架） */
async function refreshOrder() {
  try {
    if (orderId.value) {
      order.value = await getOrderDetailApi(orderId.value);
    } else if (orderNo.value) {
      const list = await getOrderListApi({ orderNo: orderNo.value });
      order.value = list[0] ?? order.value;
    }
  } catch {
    // 错误提示由请求层统一弹出
  }
}

let pollTimer: ReturnType<typeof setInterval> | undefined;
let navigated = false;

/**
 * 回到下单页：accessMode=backend 时路由由后端菜单下发（下单页 name 是资源ID，不是 EcsOrderCreate），
 * 因此统一按 path 跳转，避免 name 匹配不到导致跳转失败。
 */
function backToCreate() {
  void router.push({ path: '/ecs/order/create' });
}

/** 支付成功：回到下单页继续开下一单（弹窗事件与轮询可能同时命中，只跳一次） */
function onFinished() {
  if (navigated) return;
  navigated = true;
  message.success('支付成功，正在返回下单页');
  backToCreate();
}

async function loadOrder() {
  if (!orderId.value && !orderNo.value) {
    return;
  }
  loading.value = true;
  try {
    await refreshOrder();
    if (!order.value) {
      return;
    }
    if (waitPay.value <= 0) {
      onFinished();
      return;
    }
    collectOpen.value = true;
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void loadOrder();
  // 扫码支付由支付中心异步回写订单，轮询到付清即可自动回下单页（不必等收银员点查单）
  pollTimer = setInterval(async () => {
    if (navigated || !order.value || loading.value) return;
    await refreshOrder();
    if (waitPay.value <= 0) onFinished();
  }, 2000);
});

onUnmounted(() => {
  if (pollTimer) clearInterval(pollTimer);
});
</script>

<template>
  <Page>
    <Card title="订单支付">
      <Spin :spinning="loading">
        <Alert
          v-if="!order"
          message="未找到待支付订单，请从收银台下单后进入本页"
          show-icon
          type="warning"
        />
        <template v-else>
          <div class="rounded-md bg-muted/50 p-3 text-sm">
            <div class="mb-2">
              订单号 <b>{{ order.orderNo || '-' }}</b>
              <span class="ml-3 text-muted-foreground">
                商品 {{ order.itemCount ?? order.items?.length ?? 0 }} 种 /
                {{ order.totalQuantity ?? 0 }} 件
              </span>
            </div>
            应付 <b>{{ formatMoney(payAmount) }}</b>
            <span class="mx-2 text-muted-foreground">|</span>
            已收 <b>{{ formatMoney(paidAmount) }}</b>
            <span class="mx-2 text-muted-foreground">|</span>
            待收
            <b class="text-primary">{{ formatMoney(waitPay) }}</b>
          </div>

          <div
            v-if="order.items?.length"
            class="mt-3 rounded-md border border-border p-3 text-sm"
          >
            <div class="mb-2 font-semibold">商品明细</div>
            <div
              v-for="(item, index) in order.items"
              :key="item.id ?? index"
              class="flex justify-between py-1"
            >
              <span>
                {{ item.productName }}
                <span class="text-xs text-muted-foreground">
                  × {{ item.quantity }}
                </span>
              </span>
              <span>¥{{ formatMoney(item.price) }}</span>
            </div>
          </div>

          <div class="mt-3 text-xs text-muted-foreground">
            在收款窗口选择渠道完成收款；订单付清后将自动返回下单页继续开单。
            支持现金与扫码等多种方式组合收款。
          </div>

          <Space class="mt-4">
            <Button
              v-if="!collectOpen && waitPay > 0"
              type="primary"
              @click="collectOpen = true"
            >
              继续收款
            </Button>
            <Button @click="backToCreate">返回下单</Button>
          </Space>
        </template>
      </Spin>
    </Card>

    <!-- 复用订单列表的收款弹窗：现金即刻入账、扫码渲染二维码、支持查单与组合收款 -->
    <CollectModal
      v-model:open="collectOpen"
      :order="order"
      @finished="onFinished"
      @paid="refreshOrder"
    />
  </Page>
</template>
