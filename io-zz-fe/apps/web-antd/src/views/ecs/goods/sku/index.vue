<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  GoodsSkuDTO,
  GoodsSkuPageQuery,
  GoodsSpuDTO,
  OrderDeliveryType,
  OrderItemType,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getAvailableDeliveryTypesByType,
  getGoodsSkuDeliveryTypeOptions,
  getGoodsSkuPageApi,
  getGoodsSkuStatusOptions,
  getGoodsSkuTypeOptions,
  getGoodsSpuListApi,
  GOODS_SKU_DELIVERY_TYPE_OPTIONS,
  GOODS_SKU_TYPE_OPTIONS,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import GoodsSkuDetail from './detail.vue';
import GoodsSkuUpsert from './upsert.vue';

const route = useRoute();
const router = useRouter();

/** 由 SPU 列表「SKU」按钮带入的预设筛选 */
const presetSpuId = ref<number>();
const presetSpuName = ref<string>();

const queryForm = reactive<{
  name?: string;
  spuId?: number;
  status?: EnableStatus;
}>({
  name: undefined,
  spuId: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<GoodsSkuDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
/** 商品类型 / 履约方式字典（内置兜底作为初值） */
const typeOptions = ref<WebOption[]>(GOODS_SKU_TYPE_OPTIONS);
const deliveryTypeOptions = ref<WebOption[]>(GOODS_SKU_DELIVERY_TYPE_OPTIONS);
const spuOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof GoodsSkuUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: 'SKU编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: 'SKU名称', minWidth: 160 },
  { dataIndex: 'spuName', key: 'spuName', title: '所属SPU', width: 160 },
  { dataIndex: 'categoryName', key: 'categoryName', title: '分类', width: 120 },
  { dataIndex: 'brandName', key: 'brandName', title: '品牌', width: 120 },
  { dataIndex: 'image', key: 'image', title: '图片', width: 100 },
  { dataIndex: 'price', key: 'price', title: '销售价', width: 110 },
  { dataIndex: 'type', key: 'type', title: '商品类型', width: 100 },
  {
    dataIndex: 'deliveryMethods',
    key: 'deliveryMethods',
    title: '支持履约方式',
    width: 220,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 140,
  },
];

const presetBanner = computed(() =>
  presetSpuId.value !== undefined
    ? {
        id: presetSpuId.value,
        name: presetSpuName.value || `ID ${presetSpuId.value}`,
      }
    : undefined,
);

function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

function typeText(type?: OrderItemType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function deliveryTypeText(code?: OrderDeliveryType) {
  return (
    deliveryTypeOptions.value.find((item) => item.code === code)?.name ??
    code ??
    '-'
  );
}

/** 未显式声明时按商品类型的可用集合展示（后端 Sku.ProductType 口径） */
function defaultDeliveryCodes(row: GoodsSkuDTO): OrderDeliveryType[] {
  return getAvailableDeliveryTypesByType(row.type, typeOptions.value);
}

async function loadData() {
  loading.value = true;
  try {
    const { name, spuId, status } = queryForm;
    const params: GoodsSkuPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (name) params.name = name;
    if (spuId) params.spuId = spuId;
    if (status) params.status = status;
    const pageData = await getGoodsSkuPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.name = undefined;
  queryForm.spuId = presetSpuId.value;
  queryForm.status = undefined;
  handleSearch();
}

function clearPreset() {
  presetSpuId.value = undefined;
  presetSpuName.value = undefined;
  queryForm.spuId = undefined;
  router.replace({ path: '/ecs/goods/sku' });
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: GoodsSkuDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: GoodsSkuDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 从 SPU「SKU」按钮跳转带入的查询参数 */
watch(
  () => route.query,
  (query) => {
    const spuId = query.spuId ? Number(query.spuId) : undefined;
    if (spuId && Number.isInteger(spuId)) {
      presetSpuId.value = spuId;
      presetSpuName.value =
        typeof query.spuName === 'string' ? query.spuName : undefined;
      queryForm.spuId = spuId;
    }
  },
  { immediate: true },
);

onMounted(async () => {
  const options = await getGoodsSkuStatusOptions();
  statusOptions.value = options;
  // 候选字典加载失败由 API 层回退内置字典，不阻塞列表加载
  getGoodsSkuTypeOptions().then((list) => {
    typeOptions.value = list;
  });
  getGoodsSkuDeliveryTypeOptions().then((list) => {
    deliveryTypeOptions.value = list;
  });
  await getGoodsSpuListApi({ status: 'ENABLE', limitSize: 1000 })
    .then((list: GoodsSpuDTO[]) => {
      spuOptions.value = list.map((s) => ({ label: s.name, value: s.id }));
    })
    .catch(() => {});
  await loadData();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template v-if="presetBanner" #tip>
        <div
          class="flex items-center justify-between rounded bg-muted px-3 py-2 text-sm"
        >
          <span
            >当前筛选 SPU：<b>{{ presetBanner.name }}</b></span
          >
          <Button size="small" type="link" @click="clearPreset"
            >查看全部 SKU</Button
          >
        </div>
      </template>

      <Form.Item label="SKU名称" name="name">
        <Input
          v-model:value="queryForm.name"
          allow-clear
          class="w-48"
          placeholder="请输入SKU名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="所属SPU" name="spuId">
        <Select
          v-model:value="queryForm.spuId"
          allow-clear
          class="w-48"
          placeholder="请选择SPU"
          :options="spuOptions"
          :disabled="!!presetSpuId"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-36"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增SKU</Button>
      </template>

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
        :scroll="{ x: 1500 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'spuName'">
            {{ (record as GoodsSkuDTO).spuName || '-' }}
          </template>
          <template v-if="column.key === 'categoryName'">
            {{ (record as GoodsSkuDTO).categoryName || '-' }}
          </template>
          <template v-if="column.key === 'brandName'">
            {{ (record as GoodsSkuDTO).brandName || '-' }}
          </template>
          <template v-if="column.key === 'image'">
            <img
              v-if="(record as GoodsSkuDTO).image"
              :src="(record as GoodsSkuDTO).image"
              alt="图片"
              class="h-8 w-8 rounded border border-border object-contain"
            />
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'price'">
            {{
              (record as GoodsSkuDTO).price != null
                ? `¥${(record as GoodsSkuDTO).price}`
                : '-'
            }}
          </template>
          <template v-if="column.key === 'type'">
            {{ typeText((record as GoodsSkuDTO).type) }}
          </template>
          <template v-if="column.key === 'deliveryMethods'">
            <template v-if="(record as GoodsSkuDTO).deliveryMethods?.length">
              <Tag
                v-for="code in (record as GoodsSkuDTO).deliveryMethods ?? []"
                :key="code"
                class="m-0"
              >
                {{ deliveryTypeText(code) }}
              </Tag>
            </template>
            <template v-else>
              <span
                v-if="defaultDeliveryCodes(record as GoodsSkuDTO).length > 1"
                class="mr-1 text-xs text-muted-foreground"
              >
                按缺省
              </span>
              <Tag
                v-for="code in defaultDeliveryCodes(record as GoodsSkuDTO)"
                :key="code"
                class="m-0"
              >
                {{ deliveryTypeText(code) }}
              </Tag>
            </template>
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as GoodsSkuDTO).status === 'ENABLE'
                  ? 'success'
                  : 'error'
              "
            >
              {{ statusText((record as GoodsSkuDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as GoodsSkuDTO)"
                >详情</Button
              >
              <Button
                size="small"
                type="link"
                @click="openEdit(record as GoodsSkuDTO)"
                >修改</Button
              >
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="SKU详情"
      width="640px"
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
        :spu-id="presetSpuId"
        :spu-name="presetSpuName"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false"
            >取消</Button
          >
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
            >保存</Button
          >
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
