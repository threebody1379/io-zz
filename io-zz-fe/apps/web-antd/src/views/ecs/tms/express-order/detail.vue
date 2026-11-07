<script setup lang="ts">
import type {
  ExpressOrderDTO,
  ExpressOrderStatusDTO,
  TmsExpressOrderStatus,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, Descriptions, Divider, message, Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  dispatchExpressOrderApi,
  getExpressOrderDetailApi,
  getExpressOrderStatusOptions,
  queryExpressOrderStatusApi,
} from '#/api';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 发货后需要刷新列表 / 重新加载 */
  updated: [];
}>();

const STATUS_COLOR: Record<TmsExpressOrderStatus, string> = {
  PENDING: 'default',
  IN_TRANSIT: 'processing',
  DELIVERED: 'cyan',
  SIGNED: 'success',
  EXCEPTION: 'error',
  CANCELLED: 'default',
};

const loading = ref(false);
const detailData = ref<null | ExpressOrderDTO>(null);

/** 状态下拉字典（用于状态文本兜底） */
const statusTextMap = ref<Record<string, string>>({});

/** 承运商当前状态（点击查询后填充） */
const channelStatus = ref<null | ExpressOrderStatusDTO>(null);
const querying = ref(false);

/** 是否可发货（仅待发货单允许手工补发） */
const canDispatch = computed(
  () => detailData.value?.status === 'PENDING',
);

function statusText(status?: TmsExpressOrderStatus) {
  if (status && statusTextMap.value[status]) {
    return statusTextMap.value[status];
  }
  return status ?? '-';
}

/** 查询承运商当前状态（只读） */
async function handleQueryStatus() {
  if (props.id === undefined) return;
  querying.value = true;
  channelStatus.value = null;
  try {
    const result = await queryExpressOrderStatusApi({ expressOrderId: props.id });
    channelStatus.value = result;
  } catch {
    // 错误提示由请求层统一处理
  } finally {
    querying.value = false;
  }
}

/** 发货下单取号（手工补发 / 失败补偿） */
async function handleDispatch() {
  if (props.id === undefined) return;
  try {
    await dispatchExpressOrderApi({ expressOrderId: props.id });
    message.success('发货成功');
    channelStatus.value = null;
    emit('updated');
    if (props.id !== undefined) {
      detailData.value = await getExpressOrderDetailApi(props.id);
    }
  } catch {
    // 错误提示由请求层统一处理
  }
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      const [options] = await Promise.all([
        getExpressOrderStatusOptions(),
        id !== undefined && Number.isInteger(id) && id > 0
          ? getExpressOrderDetailApi(id as number).then((detail) => {
              detailData.value = detail;
            })
          : Promise.resolve(),
      ]);
      statusTextMap.value = Object.fromEntries(
        options.map((item) => [item.code, item.name]),
      );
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
      <!-- 操作区 -->
      <div class="mb-4 flex items-center gap-2">
        <Button :disabled="!canDispatch" type="primary" @click="handleDispatch">
          发货
        </Button>
        <Button :loading="querying" @click="handleQueryStatus">
          查询承运商状态
        </Button>
      </div>

      <!-- 承运商当前状态 -->
      <div
        v-if="channelStatus"
        class="mb-4 rounded-md border border-border bg-muted/40 p-3"
      >
        <div class="mb-2 text-sm font-semibold">承运商当前状态</div>
        <Descriptions :column="2" size="small">
          <Descriptions.Item label="本地状态">
            <Tag :color="STATUS_COLOR[channelStatus.localStatus as TmsExpressOrderStatus]">
              {{ statusText(channelStatus.localStatus) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="承运商状态">
            <Tag :color="STATUS_COLOR[channelStatus.channelStatus as TmsExpressOrderStatus]">
              {{ statusText(channelStatus.channelStatus) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="原始状态编码">
            {{ channelStatus.rawStatus || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="状态时间">
            {{ formatDateTime(channelStatus.time) }}
          </Descriptions.Item>
          <Descriptions.Item label="说明" :span="2">
            {{ channelStatus.description || '-' }}
          </Descriptions.Item>
        </Descriptions>
      </div>

      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">物流单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.expressOrderNo || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">承运商运单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.trackingNo || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联订单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orderNo || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="STATUS_COLOR[detailData.status as TmsExpressOrderStatus]">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">包裹件数</div>
            <div class="mt-1 break-all text-sm">{{ detailData.quantity ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">计费重量(kg)</div>
            <div class="mt-1 break-all text-sm">{{ detailData.weight ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">运费</div>
            <div class="mt-1 break-all text-sm">{{ detailData.freightAmount ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发货时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.shipTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">送达/签收时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.deliveryTime) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">所属组织</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orgName || '-' }}</div>
          </div>
        </div>
      </section>

      <Divider />

      <!-- 承运商档案 -->
      <section v-if="detailData.supplier">
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">承运商</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">承运商编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.supplier.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型</div>
            <div class="mt-1 break-all text-sm">{{ detailData.supplier.type || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">说明</div>
            <div class="mt-1 break-all text-sm">{{ detailData.supplier.description || '-' }}</div>
          </div>
        </div>
      </section>

      <Divider v-if="detailData.supplier" />

      <!-- 收发信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">收发信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">发货人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.senderName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发货电话</div>
            <div class="mt-1 break-all text-sm">{{ detailData.senderPhone || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">发货地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.senderAddress || '-' }}</div>
          </div>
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
            <div class="mt-1 break-all text-sm">{{ detailData.receiverAddress || '-' }}</div>
          </div>
        </div>
      </section>

      <Divider />

      <!-- 系统信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
