<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreFreezeStatus,
  WmsCoreStockFreezeDTO,
  WmsCoreStockFreezeQuery,
  WmsCoreWarehouseDTO,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';
import { useWindowSize } from '@vueuse/core';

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

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreFreezeStatusOptions,
  getWmsCoreStockFreezePageApi,
  getWmsCoreWarehouseListApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsStockOperation from '../inventory/stock-operation.vue';
import WmsStockFreezeDetail from './detail.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  relatedOrderNo?: string;
  status?: WmsCoreFreezeStatus;
  warehouseId?: number;
}>({
  code: undefined,
  relatedOrderNo: undefined,
  status: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreStockFreezeDTO[]>([]);
const total = ref(0);

const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 解冻抽屉 */
const unfreezeOpen = ref(false);
const operationFreeze = ref<null | WmsCoreStockFreezeDTO>(null);
const operationRef = ref<InstanceType<typeof WmsStockOperation>>();

/** 视口宽度：窄屏抽屉占满，中屏按比例收窄，宽屏保持固定宽度 */
const { width: viewportWidth } = useWindowSize();
const detailDrawerWidth = computed(() => {
  if (viewportWidth.value < 768) return '100%';
  if (viewportWidth.value < 1200) return '80%';
  return '620px';
});
const operationDrawerWidth = computed(() => {
  if (viewportWidth.value < 768) return '100%';
  if (viewportWidth.value < 1200) return '70%';
  return '520px';
});

/** 列表列定义 */
const columns: TableColumnsType = [
  {
    dataIndex: 'code',
    key: 'code',
    title: '冻结单号',
    minWidth: 160,
    ellipsis: true,
  },
  {
    dataIndex: 'lpnCode',
    key: 'lpnCode',
    title: 'LPN 编码',
    minWidth: 140,
    ellipsis: true,
  },
  {
    dataIndex: 'skuName',
    key: 'skuName',
    title: 'SKU',
    minWidth: 160,
    ellipsis: true,
  },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '仓库',
    width: 120,
    ellipsis: true,
  },
  { dataIndex: 'freezeQty', key: 'freezeQty', title: '冻结数量', width: 100 },
  { dataIndex: 'releasedQty', key: 'releasedQty', title: '已解冻', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'reason',
    key: 'reason',
    title: '冻结原因',
    minWidth: 140,
    ellipsis: true,
  },
  {
    dataIndex: 'relatedOrderNo',
    key: 'relatedOrderNo',
    title: '关联单号',
    minWidth: 150,
    ellipsis: true,
  },
  {
    dataIndex: 'releaseTime',
    key: 'releaseTime',
    title: '解冻时间',
    width: 160,
  },
  { dataIndex: 'createTime', key: 'createTime', title: '冻结时间', width: 160 },
  { key: 'operation', title: '操作', fixed: 'right', width: 120 },
];

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function statusText(status?: WmsCoreFreezeStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

function statusColor(status?: WmsCoreFreezeStatus) {
  if (status === 'FREEZING') return 'processing';
  if (status === 'PARTIAL_RELEASED') return 'warning';
  if (status === 'RELEASED') return 'success';
  return 'default';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreStockFreezeQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.relatedOrderNo)
      params.relatedOrderNo = queryForm.relatedOrderNo.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getWmsCoreStockFreezePageApi(params);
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
  queryForm.relatedOrderNo = undefined;
  queryForm.warehouseId = undefined;
  queryForm.status = undefined;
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

function openDetail(row: WmsCoreStockFreezeDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

/** 打开解冻抽屉（version 取冻结单版本） */
function openUnfreeze(row: WmsCoreStockFreezeDTO) {
  operationFreeze.value = row;
  unfreezeOpen.value = true;
}

async function handleOperationSave() {
  await operationRef.value?.submit();
}

function handleOperationSuccess() {
  unfreezeOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getWmsCoreFreezeStatusOptions()
    .then((list) => {
      statusOptions.value = list;
    })
    .catch(() => {
      statusOptions.value = [];
    });
  getWmsCoreWarehouseListApi({ limitSize: 200 })
    .then((list) => {
      warehouseOptions.value = (list ?? []).map(
        (item: WmsCoreWarehouseDTO) => ({
          label: item.name || item.code || String(item.id),
          value: item.id,
        }),
      );
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          冻结单由库存台账的「库存冻结」动作生成；解冻在此发起，支持部分解冻，数量变更不可直接编辑。
        </span>
      </template>
      <Form.Item label="冻结单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入冻结单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择状态"
        />
      </Form.Item>
      <Form.Item label="关联单号" name="relatedOrderNo">
        <Input
          v-model:value="queryForm.relatedOrderNo"
          allow-clear
          class="w-40"
          placeholder="请输入关联单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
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
        :scroll="{ x: 'max-content' }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'skuName'">
            <div class="truncate text-sm">{{ record.skuName || '-' }}</div>
            <div class="truncate text-xs text-muted-foreground">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template v-if="column.key === 'freezeQty'">{{
            fmt(record.freezeQty)
          }}</template>
          <template v-if="column.key === 'releasedQty'">{{
            fmt(record.releasedQty)
          }}</template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">{{
              statusText(record.status)
            }}</Tag>
          </template>
          <template v-if="column.key === 'releaseTime'">{{
            formatDateTime(record.releaseTime)
          }}</template>
          <template v-if="column.key === 'createTime'">{{
            formatDateTime(record.createTime)
          }}</template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsCoreStockFreezeDTO)"
                >详情</Button
              >
              <Button
                v-if="record.status !== 'RELEASED'"
                size="small"
                type="link"
                @click="openUnfreeze(record as WmsCoreStockFreezeDTO)"
              >
                解冻
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="冻结单详情"
      :width="detailDrawerWidth"
    >
      <WmsStockFreezeDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="unfreezeOpen"
      destroy-on-close
      placement="right"
      title="解冻库存"
      :width="operationDrawerWidth"
    >
      <WmsStockOperation
        v-if="unfreezeOpen"
        ref="operationRef"
        action="unfreeze"
        :freeze="operationFreeze"
        @success="handleOperationSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button
            :disabled="!!operationRef?.saving"
            @click="unfreezeOpen = false"
            >取消</Button
          >
          <Button
            :loading="!!operationRef?.saving"
            type="primary"
            @click="handleOperationSave"
            >提交</Button
          >
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
