<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  SkuDTO,
  WmsCoreWarehouseDTO,
  WmsTransferStatus,
  WmsTransferType,
  WmsTransferUpsertParams,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  DatePicker,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Table,
} from 'ant-design-vue';

import {
  getSkuListApi,
  getWmsCoreWarehouseListApi,
  getWmsTransferDetailApi,
  getWmsTransferStatusOptions,
  getWmsTransferTypeOptions,
  upsertWmsTransferApi,
} from '#/api';
import { DATE_TIME_FORMAT_ISO } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

interface ItemRow {
  /** 表格临时行键（非后端 ID） */
  key: number;
  id?: number;
  lineNo: number;
  skuId?: number;
  skuCode?: string;
  skuName?: string;
  batchNo?: string;
  expiryDate?: string;
  planQty?: number;
  shippedQty?: number;
  receivedQty?: number;
  remark?: string;
}

const loading = ref(false);
const saving = ref(false);
const formRef = ref();
const isEdit = ref(false);
const status = ref<WmsTransferStatus>();

const form = reactive<{
  code?: string;
  fromWarehouseId?: number;
  id?: number;
  planDate?: string;
  remark?: string;
  sourceOrderNo?: string;
  toWarehouseId?: number;
  transferType: WmsTransferType;
  version?: number;
}>({
  code: undefined,
  fromWarehouseId: undefined,
  id: undefined,
  planDate: undefined,
  remark: undefined,
  sourceOrderNo: undefined,
  toWarehouseId: undefined,
  transferType: 'INTER_WAREHOUSE',
  version: undefined,
});

const rows = ref<ItemRow[]>([]);
const removedItemIds = ref<number[]>([]);
let rowKey = 0;
let originalHadSourceOrderNo = false;
let originalHadPlanDate = false;

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const skuOptions = ref<
  { code?: string; label: string; name: string; value: number }[]
>([]);

const rules: Record<string, RuleObject | RuleObject[]> = {
  transferType: [
    { required: true, message: '请选择调拨类型', trigger: 'change' },
  ],
  fromWarehouseId: [
    { required: true, message: '请选择调出仓', trigger: 'change' },
  ],
  toWarehouseId: [
    { required: true, message: '请选择调入仓', trigger: 'change' },
  ],
};

const itemColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuId', key: 'skuId', title: 'SKU', minWidth: 300 },
  { dataIndex: 'batchNo', key: 'batchNo', title: '指定批次', width: 130 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '指定效期', width: 140 },
  { dataIndex: 'planQty', key: 'planQty', title: '计划数量', width: 120 },
  { dataIndex: 'shippedQty', key: 'shippedQty', title: '已发', width: 100 },
  { dataIndex: 'receivedQty', key: 'receivedQty', title: '已收', width: 100 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 140 },
  { key: 'operation', title: '操作', fixed: 'right', width: 70 },
];

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function rowLocked(row: ItemRow) {
  return Number(row.shippedQty ?? 0) > 0 || Number(row.receivedQty ?? 0) > 0;
}

function resetForm() {
  form.code = undefined;
  form.fromWarehouseId = undefined;
  form.id = undefined;
  form.planDate = undefined;
  form.remark = undefined;
  form.sourceOrderNo = undefined;
  form.toWarehouseId = undefined;
  form.transferType = 'INTER_WAREHOUSE';
  form.version = undefined;
  rows.value = [];
  removedItemIds.value = [];
  rowKey = 0;
  originalHadSourceOrderNo = false;
  originalHadPlanDate = false;
  status.value = undefined;
  isEdit.value = false;
}

function nextLineNo() {
  let max = 0;
  for (const row of rows.value) {
    max = Math.max(max, row.lineNo);
  }
  return max + 1;
}

function addItem() {
  rows.value.push({ key: ++rowKey, lineNo: nextLineNo(), planQty: undefined });
}

function removeItem(row: ItemRow) {
  if (rowLocked(row)) {
    message.error('已发运 / 收货的明细行不能删除');
    return;
  }
  if (row.id !== undefined) removedItemIds.value.push(row.id);
  rows.value = rows.value.filter((item) => item.key !== row.key);
}

function handleSkuChange(row: ItemRow, value: SelectValue) {
  const skuId = typeof value === 'number' ? value : undefined;
  const sku = skuOptions.value.find((item) => item.value === skuId);
  row.skuId = skuId;
  row.skuCode = sku?.code;
  row.skuName = sku?.name;
}

function handleTransferTypeChange(value: SelectValue) {
  form.transferType =
    typeof value === 'string' ? (value as WmsTransferType) : 'INTER_WAREHOUSE';
}

function handleFromWarehouseChange(value: SelectValue) {
  form.fromWarehouseId = typeof value === 'number' ? value : undefined;
}

function handleToWarehouseChange(value: SelectValue) {
  form.toWarehouseId = typeof value === 'number' ? value : undefined;
}

async function loadCandidates() {
  const [types, statuses, warehouses, skus] = await Promise.all([
    getWmsTransferTypeOptions().catch(() => []),
    getWmsTransferStatusOptions().catch(() => []),
    getWmsCoreWarehouseListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as WmsCoreWarehouseDTO[],
    ),
    getSkuListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as SkuDTO[],
    ),
  ]);
  typeOptions.value = types;
  statusOptions.value = statuses;
  warehouseOptions.value = warehouses.map((item) => ({
    label: item.name || item.code || String(item.id),
    value: item.id,
  }));
  skuOptions.value = skus.map((item) => ({
    code: item.code,
    label: `${item.code || ''} ${item.name || ''}`.trim(),
    name: item.name,
    value: item.id,
  }));
}

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsTransferDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.transferType = detail.transferType ?? 'INTER_WAREHOUSE';
      form.fromWarehouseId = detail.fromWarehouseId;
      form.toWarehouseId = detail.toWarehouseId;
      form.sourceOrderNo = detail.sourceOrderNo;
      form.planDate = detail.planDate;
      form.remark = detail.remark;
      form.version = detail.version;
      status.value = detail.status;
      originalHadSourceOrderNo = !!detail.sourceOrderNo;
      originalHadPlanDate = !!detail.planDate;
      rows.value = (detail.items ?? []).map((item) => ({
        key: ++rowKey,
        id: item.id,
        lineNo: item.lineNo ?? 0,
        skuId: item.skuId,
        skuCode: item.skuCode,
        skuName: item.skuName,
        batchNo: item.batchNo,
        expiryDate: item.expiryDate,
        planQty: item.planQty,
        shippedQty: item.shippedQty,
        receivedQty: item.receivedQty,
        remark: item.remark,
      }));
    } catch {
      message.error('调拨单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

loadCandidates();

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  if (status.value && status.value !== 'CREATED') {
    message.error('当前状态不允许修改调拨单');
    return false;
  }
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  if (form.fromWarehouseId && form.fromWarehouseId === form.toWarehouseId) {
    message.error('调出仓与调入仓不能相同');
    return false;
  }
  if (rows.value.length === 0) {
    message.error('请至少添加一条计划明细');
    return false;
  }
  for (const row of rows.value) {
    if (!row.skuId) {
      message.error(`第 ${row.lineNo} 行请选择 SKU`);
      return false;
    }
    if (!row.planQty || row.planQty <= 0) {
      message.error(`第 ${row.lineNo} 行计划数量必须大于 0`);
      return false;
    }
  }

  saving.value = true;
  try {
    const params: WmsTransferUpsertParams = {
      transferType: form.transferType,
      fromWarehouseId: form.fromWarehouseId,
      toWarehouseId: form.toWarehouseId,
      sourceOrderNo: form.sourceOrderNo?.trim() || undefined,
      planDate: form.planDate || undefined,
      remark: form.remark?.trim() || undefined,
      items: rows.value.map((row) => ({
        id: row.id,
        lineNo: row.lineNo,
        skuId: row.skuId as number,
        skuCode: row.skuCode,
        skuName: row.skuName,
        batchNo: row.batchNo?.trim() || undefined,
        expiryDate: row.expiryDate || undefined,
        planQty: row.planQty as number,
        remark: row.remark?.trim() || undefined,
      })),
    };
    if (isEdit.value) {
      params.id = form.id;
      params.version = form.version;
      if (removedItemIds.value.length > 0) {
        params.removedItemIds = [...removedItemIds.value];
      }
      const nullFields: string[] = [];
      if (originalHadSourceOrderNo && !params.sourceOrderNo) {
        nullFields.push('sourceOrderNo');
      }
      if (originalHadPlanDate && !params.planDate) nullFields.push('planDate');
      if (nullFields.length > 0) params.updateNullFields = nullFields;
    }
    await upsertWmsTransferApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      v-if="isEdit && status && status !== 'CREATED'"
      class="mb-4"
      message="当前状态不允许修改调拨单"
      :description="`当前状态为「${statusOptions.find((item) => item.code === status)?.name ?? status}」，请通过发运 / 收货动作推进流程。`"
      show-icon
      type="warning"
    />
    <Form
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="form"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item v-if="isEdit" label="调拨单号">
        <Input :value="form.code" disabled />
      </Form.Item>
      <Form.Item label="调拨类型" name="transferType">
        <Select
          :disabled="isEdit"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          :value="form.transferType"
          placeholder="请选择调拨类型"
          @change="handleTransferTypeChange"
        />
      </Form.Item>
      <Form.Item label="调出仓" name="fromWarehouseId">
        <Select
          :options="warehouseOptions"
          :value="form.fromWarehouseId"
          placeholder="请选择调出仓"
          show-search
          @change="handleFromWarehouseChange"
        />
      </Form.Item>
      <Form.Item label="调入仓" name="toWarehouseId">
        <Select
          :options="warehouseOptions"
          :value="form.toWarehouseId"
          placeholder="请选择调入仓"
          show-search
          @change="handleToWarehouseChange"
        />
      </Form.Item>
      <Form.Item label="来源单号" name="sourceOrderNo">
        <Input
          v-model:value="form.sourceOrderNo"
          placeholder="请输入来源业务单号"
        />
      </Form.Item>
      <Form.Item label="计划发运时间" name="planDate">
        <DatePicker
          v-model:value="form.planDate"
          class="w-full"
          show-time
          :value-format="DATE_TIME_FORMAT_ISO"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>

    <div class="mb-3 flex items-center justify-between">
      <span class="text-sm font-semibold">计划明细</span>
      <Button size="small" type="dashed" @click="addItem">+ 添加明细</Button>
    </div>
    <Table
      :columns="itemColumns"
      :data-source="rows"
      :pagination="false"
      :scroll="{ x: 1200 }"
      row-key="key"
      size="small"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'skuId'">
          <Select
            :disabled="rowLocked(record as ItemRow)"
            :options="skuOptions"
            :value="(record as ItemRow).skuId"
            class="w-full"
            placeholder="搜索 SKU 编码 / 名称"
            show-search
            @change="handleSkuChange(record as ItemRow, $event)"
          />
        </template>
        <template v-else-if="column.key === 'batchNo'">
          <Input
            v-model:value="(record as ItemRow).batchNo"
            :disabled="rowLocked(record as ItemRow)"
            placeholder="可指定批次"
          />
        </template>
        <template v-else-if="column.key === 'expiryDate'">
          <DatePicker
            v-model:value="(record as ItemRow).expiryDate"
            :disabled="rowLocked(record as ItemRow)"
            class="w-full"
            value-format="YYYY-MM-DD"
          />
        </template>
        <template v-else-if="column.key === 'planQty'">
          <InputNumber
            v-model:value="(record as ItemRow).planQty"
            :disabled="rowLocked(record as ItemRow)"
            :min="0.001"
            :precision="3"
            class="w-full"
          />
        </template>
        <template
          v-else-if="
            ['shippedQty', 'receivedQty'].includes(column.key as string)
          "
        >
          {{
            fmtQty(
              (record as ItemRow)[column.key as 'shippedQty' | 'receivedQty'],
            )
          }}
        </template>
        <template v-else-if="column.key === 'remark'">
          <Input
            v-model:value="(record as ItemRow).remark"
            :disabled="rowLocked(record as ItemRow)"
            placeholder="备注"
          />
        </template>
        <template v-else-if="column.key === 'operation'">
          <Button
            :disabled="rowLocked(record as ItemRow)"
            size="small"
            type="link"
            @click="removeItem(record as ItemRow)"
          >
            删除
          </Button>
        </template>
      </template>
    </Table>
    <div class="mt-2 text-xs text-text-tertiary">
      说明：调拨单号由后端发号器生成；调拨类型创建后不可修改；已发运 /
      收货的明细行不能修改或删除。
    </div>
  </Spin>
</template>
