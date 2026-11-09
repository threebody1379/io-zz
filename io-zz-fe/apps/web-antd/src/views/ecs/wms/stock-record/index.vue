<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsStockBizType,
  WmsStockDirection,
  WmsStockRecordDTO,
  WmsStockRecordPageQuery,
  WmsWarehouseDTO,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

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

import { formatDateTime } from '#/utils/time';

import {
  getWmsStockBizTypeOptions,
  getWmsStockDirectionOptions,
  getWmsStockRecordPageApi,
} from '#/api';
import { getWmsWarehouseListApi } from '#/api/ecs/wms-warehouse';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsStockRecordDetail from './detail.vue';
import WmsStockRecordForm from './record.vue';

/** 查询表单 */
const queryForm = reactive<{
  bizType?: WmsStockBizType;
  code?: string;
  direction?: WmsStockDirection;
  relatedOrderNo?: string;
  skuName?: string;
  warehouseId?: number;
}>({
  code: undefined,
  skuName: undefined,
  warehouseId: undefined,
  bizType: undefined,
  direction: undefined,
  relatedOrderNo: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<WmsStockRecordDTO[]>([]);
const total = ref(0);

/** 业务类型下拉选项 */
const bizTypeOptions = ref<{ code: string; name: string }[]>([]);
/** 方向下拉选项 */
const directionOptions = ref<{ code: string; name: string }[]>([]);
/** 仓库下拉选项（查询用） */
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 记录变动抽屉 */
const recordOpen = ref(false);
const recordRef = ref<InstanceType<typeof WmsStockRecordForm>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '流水单号', width: 190 },
  { dataIndex: 'warehouseName', key: 'warehouseName', title: '仓库', width: 120 },
  { dataIndex: 'skuName', key: 'skuName', title: '商品SKU', width: 200 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 120 },
  { dataIndex: 'direction', key: 'direction', title: '方向', width: 110 },
  { dataIndex: 'changeQty', key: 'changeQty', title: '变动数量', width: 90 },
  { dataIndex: 'availableAfter', key: 'availableAfter', title: '可用(前→后)', width: 170 },
  { dataIndex: 'lockedAfter', key: 'lockedAfter', title: '锁定(前→后)', width: 150 },
  { dataIndex: 'relatedOrderNo', key: 'relatedOrderNo', title: '关联单号', width: 210 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

/** 业务类型 → 文本 */
function bizTypeText(bizType?: WmsStockBizType) {
  return bizTypeOptions.value.find((item) => item.code === bizType)?.name ?? bizType ?? '-';
}

/** 方向 → 文本 */
function directionText(direction?: WmsStockDirection) {
  return directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-';
}

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value == null ? '-' : Number(value).toFixed(3);
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, skuName, warehouseId, bizType, direction, relatedOrderNo } = queryForm;
    const params: WmsStockRecordPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (code) params.code = code;
    if (skuName) params.skuName = skuName;
    if (warehouseId) params.warehouseId = warehouseId;
    if (bizType) params.bizType = bizType;
    if (direction) params.direction = direction;
    if (relatedOrderNo) params.relatedOrderNo = relatedOrderNo;
    const pageData = await getWmsStockRecordPageApi(params);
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
  queryForm.warehouseId = undefined;
  queryForm.bizType = undefined;
  queryForm.direction = undefined;
  queryForm.relatedOrderNo = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: WmsStockRecordDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openRecord() {
  recordOpen.value = true;
}

async function handleRecordSave() {
  await recordRef.value?.submit();
}

function handleRecordSuccess() {
  recordOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getWmsStockBizTypeOptions().then((options) => {
    bizTypeOptions.value = options.map((item) => ({ code: item.code, name: item.name }));
  });
  getWmsStockDirectionOptions().then((options) => {
    directionOptions.value = options.map((item) => ({ code: item.code, name: item.name }));
  });
  getWmsWarehouseListApi({ limitSize: 200 }).then((list) => {
    warehouseOptions.value = (list ?? []).map((item: WmsWarehouseDTO) => ({
      label: item.name || (item.code ?? String(item.id)),
      value: item.id,
    }));
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="流水单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-48"
          placeholder="请输入流水单号"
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
      <Form.Item label="仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          allow-clear
          class="w-44"
          placeholder="请选择仓库"
          :options="warehouseOptions"
        />
      </Form.Item>
      <Form.Item label="业务类型" name="bizType">
        <Select
          v-model:value="queryForm.bizType"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="bizTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="方向" name="direction">
        <Select
          v-model:value="queryForm.direction"
          allow-clear
          class="w-36"
          placeholder="请选择方向"
          :options="directionOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="关联单号" name="relatedOrderNo">
        <Input
          v-model:value="queryForm.relatedOrderNo"
          allow-clear
          class="w-44"
          placeholder="如订单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openRecord">记录变动</Button>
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
        :scroll="{ x: 1720 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-muted-foreground">{{ record.skuCode || '' }}</div>
          </template>
          <template v-if="column.key === 'bizType'">
            {{ bizTypeText(record.bizType) }}
          </template>
          <template v-if="column.key === 'direction'">
            <Tag :color="record.direction === 'IN' ? 'blue' : record.direction === 'OUT' ? 'orange' : 'default'">
              {{ directionText(record.direction) }}
            </Tag>
          </template>
          <template v-if="column.key === 'changeQty'">
            {{ fmt(record.changeQty) }}
          </template>
          <template v-if="column.key === 'availableAfter'">
            {{ fmt(record.availableBefore) }} → {{ fmt(record.availableAfter) }}
          </template>
          <template v-if="column.key === 'lockedAfter'">
            {{ fmt(record.lockedBefore) }} → {{ fmt(record.lockedAfter) }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as WmsStockRecordDTO)">详情</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="流水详情" width="640px">
      <WmsStockRecordDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="recordOpen"
      destroy-on-close
      placement="right"
      title="记录库存变动"
      width="520px"
    >
      <WmsStockRecordForm v-if="recordOpen" ref="recordRef" @success="handleRecordSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!recordRef?.saving" @click="recordOpen = false">取消</Button>
          <Button :loading="!!recordRef?.saving" type="primary" @click="handleRecordSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
