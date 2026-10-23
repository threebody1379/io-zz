<script setup lang="ts">
import type { EnableStatus, WebOption, ProductDTO, ProductItemDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Table, Tag } from 'ant-design-vue';

import { getProductDetailApi, getProductStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | ProductDTO>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);

const itemColumns = [
  { dataIndex: 'skuCode', key: 'skuCode', title: 'SKU 编码' },
  { dataIndex: 'spec', key: 'spec', title: '规格' },
  { dataIndex: 'price', key: 'price', title: '价格' },
  { dataIndex: 'stock', key: 'stock', title: '库存' },
  { dataIndex: 'status', key: 'status', title: '状态' },
];

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function itemStatusText(status?: EnableStatus) {
  if (!status) return '-';
  return status === 'ENABLE' ? '启用' : '禁用';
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
      detailData.value = await getProductDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getProductStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">商品信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">商品名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">分类ID</div>
          <div class="mt-1 break-all text-sm">{{ detailData.categoryId ?? '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">货号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">售价</div>
          <div class="mt-1 break-all text-sm">{{ detailData.price ?? '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">封面图</div>
          <div class="mt-1 break-all text-sm">{{ detailData.cover || '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">描述</div>
          <div class="mt-1 break-all text-sm">{{ detailData.description || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">SKU 列表</span>
      </div>
      <Table
        :columns="itemColumns"
        :data-source="detailData.items ?? []"
        :pagination="false"
        row-key="id"
        size="small"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="(record as ProductItemDTO).status === 'ENABLE' ? 'success' : 'error'">
              {{ itemStatusText((record as ProductItemDTO).status) }}
            </Tag>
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
