<script setup lang="ts">
import type { OrderStatus, WebOption, OrderDTO, OrderItemDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Table, Tag } from 'ant-design-vue';

import { getOrderDetailApi, getOrderStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | OrderDTO>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);

const itemColumns = [
  { dataIndex: 'productName', key: 'productName', title: '商品名称' },
  { dataIndex: 'skuCode', key: 'skuCode', title: 'SKU 编码' },
  { dataIndex: 'price', key: 'price', title: '单价' },
  { dataIndex: 'quantity', key: 'quantity', title: '数量' },
  { dataIndex: 'amount', key: 'amount', title: '小计' },
];

function statusText(status?: OrderStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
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

getOrderStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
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
          <div class="text-xs text-muted-foreground">会员</div>
          <div class="mt-1 break-all text-sm">{{ detailData.memberName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">总金额</div>
          <div class="mt-1 break-all text-sm">{{ detailData.totalAmount ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">实付金额</div>
          <div class="mt-1 break-all text-sm">{{ detailData.payAmount ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">订单状态</div>
          <div class="mt-1">
            <Tag>{{ statusText(detailData.orderStatus) }}</Tag>
          </div>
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

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">订单项</span>
      </div>
      <Table
        :columns="itemColumns"
        :data-source="detailData.items ?? []"
        :pagination="false"
        row-key="id"
        size="small"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'productName'">
            {{ (record as OrderItemDTO).productName || '-' }}
          </template>
        </template>
      </Table>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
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
  </Spin>
</template>
