<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, GoodsSkuDTO, GoodsSkuPageQuery } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Button, Drawer, Space, Table, Tag } from 'ant-design-vue';

import { getGoodsSkuPageApi } from '#/api';

import GoodsSkuDetail from '../sku/detail.vue';
import GoodsSkuUpsert from '../sku/upsert.vue';

/**
 * SPU 下的 SKU 管理（抽屉内列表 + 新增 / 修改 / 详情）
 * @description SPU 列表「SKU」按钮的兜底入口：环境未配置「商品SKU」菜单（后端动态路由缺失）时，
 * 直接在 SPU 页抽屉内管理该 SPU 的 SKU，避免跳转 404；菜单已配置时仍走路由跳转。
 */
const props = defineProps<{
  /** 所属 SPU（固定筛选条件，同时作为新增 SKU 的默认归属） */
  spuId?: number;
  /** 所属 SPU 名称（仅展示） */
  spuName?: string;
}>();

const loading = ref(false);
const records = ref<GoodsSkuDTO[]>([]);
const total = ref(0);
const pager = reactive({ current: 1, pageSize: 10 });

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof GoodsSkuUpsert>>();

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: 'SKU编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: 'SKU名称', minWidth: 160 },
  { dataIndex: 'price', key: 'price', title: '销售价', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 120,
  },
];

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

async function loadData() {
  if (!props.spuId) {
    records.value = [];
    total.value = 0;
    return;
  }
  loading.value = true;
  try {
    const params: GoodsSkuPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
      spuId: props.spuId,
    };
    const pageData = await getGoodsSkuPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

watch(
  () => props.spuId,
  () => {
    pager.current = 1;
    loadData();
  },
  { immediate: true },
);

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: GoodsSkuDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openDetail(row: GoodsSkuDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}
</script>

<template>
  <div class="space-y-3">
    <div class="flex items-center justify-between gap-3">
      <span class="text-sm text-muted-foreground">
        {{ spuName ? `所属SPU：${spuName}` : '' }}
      </span>
      <Button type="primary" @click="openCreate">新增SKU</Button>
    </div>

    <Table
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="{
        current: pager.current,
        pageSize: pager.pageSize,
        showSizeChanger: true,
        showTotal: (t: number) => `共 ${t} 条`,
        total,
      }"
      row-key="id"
      size="small"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'price'">
          {{ (record as GoodsSkuDTO).price != null ? `¥${(record as GoodsSkuDTO).price}` : '-' }}
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="(record as GoodsSkuDTO).status === 'ENABLE' ? 'success' : 'error'">
            {{ statusText((record as GoodsSkuDTO).status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'operation'">
          <Space>
            <Button size="small" type="link" @click="openDetail(record as GoodsSkuDTO)">
              详情
            </Button>
            <Button size="small" type="link" @click="openEdit(record as GoodsSkuDTO)">
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <Drawer
      v-model:open="detailOpen"
      destroy-on-close
      placement="right"
      title="SKU详情"
      width="620px"
    >
      <GoodsSkuDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增SKU' : '修改SKU'"
      width="560px"
    >
      <GoodsSkuUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :spu-id="spuId"
        :spu-name="spuName"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="upsertRef?.submit()"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
