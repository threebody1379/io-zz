<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, WmsInventoryDTO, WmsInventoryPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Switch,
  Table,
  Tag,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

/** 数量格式化（3 位小数；空值回退 -） */
function fmt(value?: number | null) {
  return value == null ? '-' : Number(value).toFixed(3);
}

import {
  getWmsInventoryPageApi,
  getWmsInventoryStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsInventoryDetail from './detail.vue';
import WmsInventoryUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  belowSafetyStock?: boolean;
  code?: string;
  skuName?: string;
  status?: EnableStatus;
  warehouseName?: string;
}>({
  code: undefined,
  skuName: undefined,
  warehouseName: undefined,
  status: undefined,
  belowSafetyStock: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<WmsInventoryDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<{ code: string; name: string }[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsInventoryUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '库存编码', width: 160 },
  { dataIndex: 'skuName', key: 'skuName', title: '商品SKU', minWidth: 200 },
  { dataIndex: 'warehouseName', key: 'warehouseName', title: '仓库', width: 140 },
  { dataIndex: 'availableQty', key: 'availableQty', title: '可用', width: 100 },
  { dataIndex: 'lockedQty', key: 'lockedQty', title: '锁定', width: 100 },
  { dataIndex: 'totalQty', key: 'totalQty', title: '总量', width: 100 },
  { dataIndex: 'safetyStock', key: 'safetyStock', title: '安全库存', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, skuName, warehouseName, status, belowSafetyStock } = queryForm;
    const params: WmsInventoryPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (code) params.code = code;
    if (skuName) params.skuName = skuName;
    if (warehouseName) params.warehouseName = warehouseName;
    if (status) params.status = status;
    if (belowSafetyStock) params.belowSafetyStock = true;
    const pageData = await getWmsInventoryPageApi(params);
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
  queryForm.code = undefined;
  queryForm.skuName = undefined;
  queryForm.warehouseName = undefined;
  queryForm.status = undefined;
  queryForm.belowSafetyStock = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: WmsInventoryDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsInventoryDTO) {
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

onMounted(() => {
  loadData();
  getWmsInventoryStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="库存编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-48"
          placeholder="请输入库存编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="商品SKU" name="skuName">
        <Input
          v-model:value="queryForm.skuName"
          allow-clear
          class="w-48"
          placeholder="请输入SKU名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="仓库" name="warehouseName">
        <Input
          v-model:value="queryForm.warehouseName"
          allow-clear
          class="w-48"
          placeholder="请输入仓库名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-36"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="低于安全库存" name="belowSafetyStock">
        <Switch v-model:checked="queryForm.belowSafetyStock" />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增库存</Button>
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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-muted-foreground">{{ record.skuCode || '' }}</div>
          </template>
          <template v-if="column.key === 'availableQty'">
            {{ fmt(record.availableQty) }}
          </template>
          <template v-if="column.key === 'lockedQty'">
            {{ fmt(record.lockedQty) }}
          </template>
          <template v-if="column.key === 'totalQty'">
            {{ fmt(record.totalQty) }}
          </template>
          <template v-if="column.key === 'safetyStock'">
            {{ fmt(record.safetyStock) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as WmsInventoryDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as WmsInventoryDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="库存详情" width="620px">
      <WmsInventoryDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增库存' : '修改库存'"
      width="520px"
    >
      <WmsInventoryUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
