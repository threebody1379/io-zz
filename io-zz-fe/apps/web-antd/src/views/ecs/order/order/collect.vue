<script setup lang="ts">
import type { OrderDTO, PayChannelDTO } from '#/api';

import { computed, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Tag,
} from 'ant-design-vue';
import QRCode from 'qrcode';

import {
  getOrderDetailApi,
  getPayChannelListApi,
  payOrderByChannelApi,
  processOrderApi,
} from '#/api';

const props = defineProps<{
  /** 弹窗是否可见 */
  open: boolean;
  /** 待收款订单（列表行数据，打开后按详情刷新，保证金额权威） */
  order?: null | OrderDTO;
}>();

const emit = defineEmits<{
  /** 收款动作完成（现金入账 / 生成支付单 / 查单成功），父级据此刷新列表 */
  paid: [];
  'update:open': [boolean];
}>();

const detail = ref<null | OrderDTO>(null);
const channels = ref<PayChannelDTO[]>([]);
const loading = ref(false);
const submitting = ref(false);
const querying = ref(false);

/** 收款渠道编码（pay_channel.code，现金也是一条渠道） */
const channelCode = ref<string>();
/** 本次收款金额 */
const amount = ref<number>();

/** 扫码收款结果：支付单号与二维码内容 */
const payResult = ref<null | {
  amount?: number;
  codeUrl?: string;
  payNo?: string;
  payStatus?: string;
}>(null);
const qrDataUrl = ref('');

const payAmount = computed(() => Number(detail.value?.payAmount ?? 0));
const paidAmount = computed(() => Number(detail.value?.paidAmount ?? 0));

/** 待收金额 = 应付 - 已收（后端同口径，前端只做展示与输入上限） */
const waitPay = computed(() =>
  Math.max(0, Number((payAmount.value - paidAmount.value).toFixed(2))),
);

/** 当前选择渠道：现金渠道（type=CASH）点确认即收款成功，无需二维码 */
const selectedChannel = computed(() =>
  channels.value.find((item) => item.code === channelCode.value),
);
const isCash = computed(() => selectedChannel.value?.type === 'CASH');

/** 收款渠道选项：被扫（MICRO_PAY）要扫顾客付款码，收银台收款走主扫 / 现金 */
const channelOptions = computed(() =>
  channels.value
    .filter((item) => item.scene !== 'MICRO_PAY')
    .map((item) => ({
      label: `${item.name ?? item.code}${item.scene ? `（${sceneText(item.scene)}）` : ''}`,
      value: item.code ?? '',
    })),
);

function sceneText(scene?: string) {
  const map: Record<string, string> = {
    APP: 'APP支付',
    CASH: '现金现结',
    H5: '手机网站',
    JSAPI: '公众号',
    MICRO_PAY: '付款码',
    MINI: '小程序',
    NATIVE: '扫码支付',
  };
  return scene ? (map[scene] ?? scene) : '';
}

function formatMoney(value?: null | number) {
  if (value === undefined || value === null) {
    return '0.00';
  }
  return Number(value).toFixed(2);
}

/** 载入可收款渠道（只取启用中的，现金渠道与扫码渠道一视同仁） */
async function loadChannels() {
  if (channels.value.length > 0) {
    return;
  }
  channels.value = await getPayChannelListApi({ status: 'ENABLE' });
}

/** 刷新订单详情：多次收款时金额变化需要立即反映 */
async function refreshOrder() {
  if (!props.order?.id) {
    return;
  }
  detail.value = await getOrderDetailApi(props.order.id);
}

/**
 * 收款 / 查单后的刷新：收款成功由支付中心事件异步回写订单，
 * 这里短轮询几次等回写落地，避免收银员看到「还没到账」。
 */
async function refreshUntilPaidChanged() {
  const before = paidAmount.value;
  for (let i = 0; i < 5; i++) {
    await refreshOrder();
    if (paidAmount.value > before) {
      return;
    }
    await new Promise((resolve) => setTimeout(resolve, 300));
  }
}

async function resetForm() {
  detail.value = props.order ?? null;
  payResult.value = null;
  qrDataUrl.value = '';
  loading.value = true;
  try {
    await Promise.all([loadChannels(), refreshOrder()]);
    amount.value = waitPay.value;
    // 默认选现金渠道（收银台最高频），没有现金渠道则取第一个可用渠道
    channelCode.value =
      channels.value.find((item) => item.type === 'CASH')?.code ??
      channels.value.find((item) => item.scene !== 'MICRO_PAY')?.code;
  } finally {
    loading.value = false;
  }
}

/** 渲染二维码：NATIVE / 主扫场景把 codeUrl 变成可扫的图 */
async function renderQr(text: string) {
  try {
    qrDataUrl.value = await QRCode.toDataURL(text, { margin: 1, width: 220 });
  } catch {
    qrDataUrl.value = '';
  }
}

function close() {
  emit('update:open', false);
}

async function submit() {
  const order = detail.value ?? props.order;
  if (!order?.id) {
    return;
  }
  if (!channelCode.value) {
    message.warning('请选择收款渠道');
    return;
  }
  const value = Number(amount.value ?? waitPay.value);
  if (!value || value <= 0) {
    message.warning('本次收款金额必须大于 0');
    return;
  }
  if (value > waitPay.value) {
    message.warning(`本次收款金额不能超过待收金额 ${formatMoney(waitPay.value)}`);
    return;
  }

  submitting.value = true;
  try {
    const result = await payOrderByChannelApi({
      action: 'PAY',
      id: order.id,
      amount: value,
      channelCode: channelCode.value,
    });
    const data = (result.data ?? {}) as Record<string, unknown>;
    await refreshUntilPaidChanged();
    emit('paid');

    // 现金渠道下单即收款成功：直接收尾，未付齐则留在弹窗继续收剩余金额
    if (data.payStatus === 'SUCCESS') {
      if (waitPay.value <= 0) {
        message.success('订单已付清');
        close();
      } else {
        message.success(
          `${isCash.value ? '现金收款' : '收款'} ${formatMoney(value)} 元，剩余待收 ${formatMoney(waitPay.value)} 元`,
        );
        amount.value = waitPay.value;
        payResult.value = null;
      }
      return;
    }

    payResult.value = {
      amount: value,
      codeUrl: (data.codeUrl as string) ?? undefined,
      payNo: (data.payNo as string) ?? undefined,
      payStatus: (data.payStatus as string) ?? undefined,
    };
    if (payResult.value.codeUrl) {
      await renderQr(payResult.value.codeUrl);
    }
    message.success('支付单已生成，请引导顾客完成扫码支付');
  } catch {
    // 错误提示由请求层统一弹出
  } finally {
    submitting.value = false;
  }
}

/** 查单：把渠道支付结果同步回订单（扫码支付完成后由收银员点击） */
async function handleQuery() {
  const order = detail.value ?? props.order;
  if (!order?.id) {
    return;
  }
  querying.value = true;
  try {
    await processOrderApi({ action: 'QUERY', id: order.id });
    await refreshUntilPaidChanged();
    emit('paid');
    if (waitPay.value <= 0) {
      message.success('订单已付清');
      close();
    } else {
      message.success(`已同步支付结果，剩余待收 ${formatMoney(waitPay.value)} 元`);
      payResult.value = null;
      qrDataUrl.value = '';
      amount.value = waitPay.value;
    }
  } catch {
    // 错误提示由请求层统一弹出
  } finally {
    querying.value = false;
  }
}

async function copyCodeUrl() {
  const text = payResult.value?.codeUrl;
  if (!text) {
    return;
  }
  try {
    await navigator.clipboard.writeText(text);
    message.success('二维码内容已复制');
  } catch {
    message.warning('复制失败，请手动选择文本复制');
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      resetForm();
    }
  },
  { immediate: true },
);
</script>

<template>
  <Modal
    :footer="null"
    :mask-closable="false"
    :open="open"
    :title="`订单收款 ${detail?.orderNo ?? ''}`"
    width="580px"
    @cancel="close"
  >
    <div class="rounded-md bg-muted/50 p-3 text-sm">
      应付 <b>{{ formatMoney(payAmount) }}</b>
      <span class="mx-2 text-muted-foreground">|</span>
      已收 <b>{{ formatMoney(paidAmount) }}</b>
      <span class="mx-2 text-muted-foreground">|</span>
      待收
      <b class="text-primary">{{ formatMoney(waitPay) }}</b>
      <div class="mt-1 text-xs text-muted-foreground">
        支持组合收款：分多次、多种渠道收同一订单（如先收部分现金，剩余扫码支付）。
      </div>
    </div>

    <Alert
      v-if="!loading && channelOptions.length === 0"
      class="mt-3"
      message="没有可用的收款渠道"
      show-icon
      type="warning"
    >
      <template #description>
        请先在「支付渠道」中配置启用的渠道（现金渠道类型选 CASH / 场景选 CASH）。
      </template>
    </Alert>

    <Form class="mt-3" layout="vertical">
      <Form.Item label="收款渠道" required>
        <Select
          v-model:value="channelCode"
          :disabled="submitting || waitPay <= 0"
          :options="channelOptions"
          placeholder="请选择收款渠道"
        />
      </Form.Item>
      <Form.Item label="本次收款金额" required>
        <InputNumber
          v-model:value="amount"
          :disabled="submitting || waitPay <= 0"
          :max="waitPay"
          :min="0.01"
          :precision="2"
          class="w-full"
          placeholder="请输入本次收款金额"
        />
        <div class="mt-1 text-xs text-muted-foreground">
          默认收清剩余待收；小于待收即部分收款，可换其它渠道继续收剩下的部分。
        </div>
      </Form.Item>
    </Form>

    <Alert
      v-if="isCash"
      class="mt-3"
      message="现金收款"
      show-icon
      type="success"
    >
      <template #description>
        确认后立即记为收款成功，无需扫码；未付齐可继续选择扫码渠道收剩余金额。
      </template>
    </Alert>
    <Alert
      v-else-if="channelCode"
      class="mt-3"
      message="扫码收款说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>生成支付单后展示二维码，顾客扫码支付成功后可点击「查询支付结果」同步。</li>
          <li>本次金额只收部分时，订单保持「部分支付」，剩余金额可继续用现金或其它渠道收取。</li>
        </ul>
      </template>
    </Alert>

    <div v-if="payResult" class="mt-3 rounded-md border border-border p-3">
      <div class="mb-1 flex flex-wrap items-center gap-2 text-sm">
        <span class="text-muted-foreground">支付单号</span>
        <span class="break-all">{{ payResult.payNo || '-' }}</span>
        <Tag color="processing">{{ payResult.payStatus || 'PAYING' }}</Tag>
        <span class="ml-auto">本次 {{ formatMoney(payResult.amount) }} 元</span>
      </div>
      <img
        v-if="qrDataUrl"
        :src="qrDataUrl"
        alt="支付二维码"
        class="mx-auto my-2 h-[220px] w-[220px]"
      />
      <div
        v-if="payResult.codeUrl"
        class="mb-2 break-all rounded bg-muted/50 p-2 text-xs text-muted-foreground"
      >
        {{ payResult.codeUrl }}
      </div>
      <Space>
        <Button v-if="payResult.codeUrl" size="small" @click="copyCodeUrl">
          复制二维码内容
        </Button>
        <Button :loading="querying" size="small" type="primary" @click="handleQuery">
          查询支付结果
        </Button>
      </Space>
    </div>

    <div class="mt-4 flex justify-end gap-2">
      <Button @click="close">关闭</Button>
      <Button
        :disabled="loading || waitPay <= 0 || !channelCode"
        :loading="submitting"
        type="primary"
        @click="submit"
      >
        {{ isCash ? '确认收款' : '生成支付单' }}
      </Button>
    </div>
  </Modal>
</template>
