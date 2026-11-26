<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AfterSaleDTO,
  AfterSaleItemDTO,
  AfterSaleStatus,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Table, Tag } from 'ant-design-vue';

import { getAfterSaleDetailApi, getAfterSaleWebOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<AfterSaleDTO | null>(null);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const reasonTypeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

const itemColumns: TableColumnsType = [
  { dataIndex: 'productName', key: 'productName', title: '商品' },
  { dataIndex: 'skuId', key: 'skuId', title: 'SKU', width: 90 },
  { dataIndex: 'quantity', key: 'quantity', title: '申请数量', width: 90 },
  { dataIndex: 'price', key: 'price', title: '单价', width: 100 },
  {
    dataIndex: 'refundAmount',
    key: 'refundAmount',
    title: '行退款',
    width: 100,
  },
  {
    dataIndex: 'exchangeSkuId',
    key: 'exchangeSkuId',
    title: '换货目标',
    width: 100,
  },
  {
    dataIndex: 'exchangeQuantity',
    key: 'exchangeQuantity',
    title: '换货数量',
    width: 90,
  },
];

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

function text(value?: null | number | string) {
  return value === undefined || value === null || value === '' ? '-' : value;
}

function formatMoney(value?: number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(2);
}

function statusColor(status?: AfterSaleStatus) {
  switch (status) {
    case 'APPROVED': {
      return 'warning';
    }
    case 'CLOSED':
    case 'REJECTED': {
      return 'error';
    }
    case 'COMPLETED': {
      return 'success';
    }
    case 'EXCHANGING':
    case 'REFUNDING': {
      return 'processing';
    }
    case 'RETURNED':
    case 'WAITING_RETURN': {
      return 'blue';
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
      const groups = await getAfterSaleWebOptions();
      typeOptions.value = groups.types ?? [];
      statusOptions.value = groups.statuses ?? [];
      reasonTypeOptions.value = groups.reasonTypes ?? [];
      featureOptions.value = groups.features ?? [];
      if (id === undefined || !Number.isInteger(id) || id <= 0) return;
      detailData.value = await getAfterSaleDetailApi(id);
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
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">售后单号</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.afterSaleNo) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">售后类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(typeOptions, detailData.type) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联订单号</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.orderNo) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">会员 / 门店</div>
            <div class="mt-1 text-sm">
              {{ text(detailData.memberId) }} / {{ text(detailData.storeId) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">申请件数</div>
            <div class="mt-1 text-sm">{{ text(detailData.applyQuantity) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">原因类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(reasonTypeOptions, detailData.reasonType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">申请时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.applyTime) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">申请原因</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.reason) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">特性</div>
            <div class="mt-1 flex flex-wrap gap-1">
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
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">金额与退款</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">申请退款金额</div>
            <div class="mt-1 text-sm">
              {{ formatMoney(detailData.refundAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">累计实际退款</div>
            <div class="mt-1 text-sm">
              {{ formatMoney(detailData.actualRefundAmount) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">退款单号</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.refundNo) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">原支付单号</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.payNo) }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">物流与审核</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">退回物流</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.returnLogisticsCompany) }} /
              {{ text(detailData.returnLogisticsNo) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">寄回时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.returnTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">换货单号（免支付）</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.exchangeOrderNo) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">换货发出物流</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.exchangeLogisticsCompany) }} /
              {{ text(detailData.exchangeLogisticsNo) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">换货发出时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.exchangeSendTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">审核人 / 时间</div>
            <div class="mt-1 text-sm">
              {{ text(detailData.auditor) }} /
              {{ formatDateTime(detailData.auditTime) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">审核备注</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.auditRemark) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">撤销原因</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.cancelReason) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">完成 / 关闭时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.finishTime) }} /
              {{ formatDateTime(detailData.closeTime) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">
              {{ text(detailData.remark) }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">售后明细</span>
        </div>
        <Table
          :columns="itemColumns"
          :data-source="(detailData.items ?? []) as AfterSaleItemDTO[]"
          :pagination="false"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'price'">
              {{ formatMoney((record as AfterSaleItemDTO).price) }}
            </template>
            <template v-if="column.key === 'refundAmount'">
              {{ formatMoney((record as AfterSaleItemDTO).refundAmount) }}
            </template>
          </template>
        </Table>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人 / 时间</div>
            <div class="mt-1 text-sm">
              {{ text(detailData.creator) }} /
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人 / 时间</div>
            <div class="mt-1 text-sm">
              {{ text(detailData.modifier) }} /
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
