<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  CustomerDTO,
  SkuDTO,
  SupplierDTO,
  WmsCoreWarehouseDTO,
  WmsInboundItemInput,
  WmsInboundPartnerType,
  WmsInboundSourceOrderType,
  WmsInboundStatus,
  WmsInboundType,
  WmsInboundUpsertParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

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
  getCustomerListApi,
  getSkuListApi,
  getSupplierListApi,
  getWmsCoreWarehouseListApi,
  getWmsInboundDetailApi,
  getWmsInboundPartnerTypeOptions,
  getWmsInboundSourceOrderTypeOptions,
  getWmsInboundTypeOptions,
  upsertWmsInboundApi,
} from '#/api';

/** 编辑 ID（不传表示新增） */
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
  receivedQty?: number;
  remark?: string;
  version?: number;
}

const EDITABLE_STATUSES: WmsInboundStatus[] = ['CREATED', 'ARRIVED'];

const loading = ref(false);
const saving = ref(false);
const formRef = ref();
const isEdit = ref(false);
const status = ref<WmsInboundStatus>();

const form = reactive<{
  code?: string;
  id?: number;
  inboundType?: WmsInboundType;
  partnerId?: number;
  partnerName?: string;
  partnerType?: WmsInboundPartnerType;
  planDate?: string;
  remark?: string;
  sourceOrderNo?: string;
  sourceOrderType?: WmsInboundSourceOrderType;
  version?: number;
  warehouseId?: number;
}>({
  code: undefined,
  id: undefined,
  inboundType: 'PURCHASE',
  partnerId: undefined,
  partnerName: undefined,
  partnerType: 'SUPPLIER',
  planDate: undefined,
  remark: undefined,
  sourceOrderNo: undefined,
  sourceOrderType: 'PURCHASE_ORDER',
  version: undefined,
});

const rows = ref<ItemRow[]>([]);
const removedItemIds = ref<number[]>([]);
let rowKey = 0;
let originalHadPlanDate = false;
let originalHadPartner = false;

const typeOptions = ref<{ code: string; name: string }[]>([]);
const sourceOrderTypeOptions = ref<{ code: string; name: string }[]>([]);
const partnerTypeOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const skuOptions = ref<
  { code?: string; label: string; name: string; value: number }[]
>([]);
const partnerOptions = ref<
  Record<WmsInboundPartnerType, { label: string; value: number }[]>
>({
  CUSTOMER: [],
  SUPPLIER: [],
  WAREHOUSE: [],
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  inboundType: [
    { required: true, message: '请选择入库类型', trigger: 'change' },
  ],
  warehouseId: [
    { required: true, message: '请选择目标仓库', trigger: 'change' },
  ],
};

const itemColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuId', key: 'skuId', title: 'SKU', minWidth: 220 },
  { dataIndex: 'batchNo', key: 'batchNo', title: '计划批次', width: 130 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '计划效期', width: 140 },
  { dataIndex: 'planQty', key: 'planQty', title: '计划数量', width: 130 },
  { dataIndex: 'receivedQty', key: 'receivedQty', title: '已收货', width: 110 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 140 },
  { key: 'operation', title: '操作', fixed: 'right', width: 70 },
];

const editable = computed(
  () => !status.value || EDITABLE_STATUSES.includes(status.value),
);

const currentPartnerOptions = computed(() =>
  form.partnerType ? partnerOptions.value[form.partnerType] : [],
);

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function resetForm() {
  form.code = undefined;
  form.id = undefined;
  form.inboundType = 'PURCHASE';
  form.partnerId = undefined;
  form.partnerName = undefined;
  form.partnerType = 'SUPPLIER';
  form.planDate = undefined;
  form.remark = undefined;
  form.sourceOrderNo = undefined;
  form.sourceOrderType = 'PURCHASE_ORDER';
  form.version = undefined;
  rows.value = [];
  removedItemIds.value = [];
  rowKey = 0;
  originalHadPlanDate = false;
  originalHadPartner = false;
  status.value = undefined;
  isEdit.value = false;
}

function nextLineNo() {
  return rows.value.reduce((max, row) => Math.max(max, row.lineNo), 0) + 1;
}

function addItem() {
  rows.value.push({ key: ++rowKey, lineNo: nextLineNo(), planQty: undefined });
}

function removeItem(row: ItemRow) {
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

function handleInboundTypeChange(value: SelectValue) {
  if (isEdit.value) return;
  const type =
    typeof value === 'string' ? (value as WmsInboundType) : undefined;
  form.partnerType = type === 'RETURN_CUSTOMER' ? 'CUSTOMER' : 'SUPPLIER';
  form.partnerId = undefined;
  form.partnerName = undefined;
}

function handlePartnerTypeChange() {
  form.partnerId = undefined;
  form.partnerName = undefined;
}

function handlePartnerChange(value: SelectValue) {
  const partnerId = typeof value === 'number' ? value : undefined;
  form.partnerId = partnerId;
  form.partnerName = currentPartnerOptions.value.find(
    (item) => item.value === partnerId,
  )?.label;
}

async function loadCandidates() {
  const [
    types,
    sourceTypes,
    partnerTypes,
    warehouses,
    skus,
    suppliers,
    customers,
  ] = await Promise.all([
    getWmsInboundTypeOptions().catch(() => []),
    getWmsInboundSourceOrderTypeOptions().catch(() => []),
    getWmsInboundPartnerTypeOptions().catch(() => []),
    getWmsCoreWarehouseListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as WmsCoreWarehouseDTO[],
    ),
    getSkuListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as SkuDTO[],
    ),
    getSupplierListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as SupplierDTO[],
    ),
    getCustomerListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as CustomerDTO[],
    ),
  ]);
  typeOptions.value = types;
  sourceOrderTypeOptions.value = sourceTypes;
  partnerTypeOptions.value = partnerTypes;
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
  partnerOptions.value = {
    CUSTOMER: customers.map((item) => ({
      label: item.name || item.code || String(item.id),
      value: item.id,
    })),
    SUPPLIER: suppliers.map((item) => ({
      label: item.name || item.code || String(item.id),
      value: item.id,
    })),
    WAREHOUSE: warehouses.map((item) => ({
      label: item.name || item.code || String(item.id),
      value: item.id,
    })),
  };
}

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsInboundDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.inboundType = detail.inboundType ?? 'PURCHASE';
      form.warehouseId = detail.warehouseId;
      form.sourceOrderType = detail.sourceOrderType ?? 'OTHER';
      form.sourceOrderNo = detail.sourceOrderNo;
      form.partnerType = detail.partnerType ?? 'SUPPLIER';
      form.partnerId = detail.partnerId;
      form.partnerName = detail.partnerName;
      form.planDate = detail.planDate;
      form.remark = detail.remark;
      form.version = detail.version;
      status.value = detail.status;
      originalHadPlanDate = !!detail.planDate;
      originalHadPartner =
        detail.partnerId !== undefined && detail.partnerId !== null;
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
        receivedQty: item.receivedQty,
        remark: item.remark,
        version: item.version,
      }));
    } catch {
      message.error('入库单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

loadCandidates();

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  if (!editable.value) {
    message.error('当前状态不允许修改入库单');
    return false;
  }
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  if (!rows.value.length) {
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
    const items: WmsInboundItemInput[] = rows.value.map((row) => ({
      id: row.id,
      lineNo: row.lineNo,
      skuId: row.skuId as number,
      skuCode: row.skuCode,
      skuName: row.skuName,
      batchNo: row.batchNo?.trim() || undefined,
      expiryDate: row.expiryDate || undefined,
      planQty: row.planQty as number,
      remark: row.remark?.trim() || undefined,
      version: row.version,
    }));
    const params: WmsInboundUpsertParams = {
      inboundType: form.inboundType,
      warehouseId: form.warehouseId,
      sourceOrderType: form.sourceOrderType ?? 'OTHER',
      sourceOrderNo: form.sourceOrderNo?.trim() || undefined,
      partnerType: form.partnerType,
      partnerId: form.partnerId,
      partnerName: form.partnerName || '',
      planDate: form.planDate || undefined,
      remark: form.remark?.trim() || undefined,
      items,
    };
    if (isEdit.value) {
      params.id = form.id;
      params.version = form.version;
      if (removedItemIds.value.length) {
        params.removedItemIds = [...removedItemIds.value];
      }
      const nullFields: string[] = [];
      if (originalHadPlanDate && !form.planDate) nullFields.push('planDate');
      if (originalHadPartner && !form.partnerId) nullFields.push('partnerId');
      if (nullFields.length) params.updateNullFields = nullFields;
    }
    await upsertWmsInboundApi(params);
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
      v-if="isEdit && !editable"
      class="mb-4"
      message="当前状态不允许修改入库单"
      description="仅「已创建」「已到货」状态可编辑；已收货的明细行也不能修改或删除。"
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
      <Form.Item v-if="isEdit" label="入库单号">
        <Input :value="form.code" disabled />
      </Form.Item>
      <Form.Item label="入库类型" name="inboundType">
        <Select
          v-model:value="form.inboundType"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择入库类型"
          @change="handleInboundTypeChange"
        />
      </Form.Item>
      <Form.Item label="目标仓库" name="warehouseId">
        <Select
          v-model:value="form.warehouseId"
          :options="warehouseOptions"
          placeholder="请选择目标仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="来源单据类型" name="sourceOrderType">
        <Select
          v-model:value="form.sourceOrderType"
          :options="
            sourceOrderTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="来源单号" name="sourceOrderNo">
        <Input
          v-model:value="form.sourceOrderNo"
          placeholder="请输入采购单 / 退货单等业务单号"
        />
      </Form.Item>
      <Form.Item label="往来方类型" name="partnerType">
        <Select
          v-model:value="form.partnerType"
          :options="
            partnerTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          @change="handlePartnerTypeChange"
        />
      </Form.Item>
      <Form.Item label="往来方" name="partnerId">
        <Select
          :key="form.partnerType"
          :options="currentPartnerOptions"
          :value="form.partnerId"
          allow-clear
          placeholder="可留空，按入库类型选择供应商 / 客户 / 仓库"
          show-search
          @change="handlePartnerChange"
        />
      </Form.Item>
      <Form.Item label="计划到货时间" name="planDate">
        <DatePicker
          v-model:value="form.planDate"
          class="w-full"
          show-time
          value-format="YYYY-MM-DDTHH:mm:ss"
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
      :scroll="{ x: 960 }"
      row-key="key"
      size="small"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'skuId'">
          <Select
            :options="skuOptions"
            :value="(record as ItemRow).skuId"
            placeholder="搜索 SKU 编码 / 名称"
            show-search
            class="w-full"
            @change="handleSkuChange(record as ItemRow, $event)"
          />
          <div
            v-if="(record as ItemRow).skuCode"
            class="text-xs text-text-tertiary"
          >
            {{ (record as ItemRow).skuCode }}
          </div>
        </template>
        <template v-else-if="column.key === 'batchNo'">
          <Input
            v-model:value="(record as ItemRow).batchNo"
            placeholder="批次"
          />
        </template>
        <template v-else-if="column.key === 'expiryDate'">
          <DatePicker
            v-model:value="(record as ItemRow).expiryDate"
            class="w-full"
            value-format="YYYY-MM-DD"
          />
        </template>
        <template v-else-if="column.key === 'planQty'">
          <InputNumber
            v-model:value="(record as ItemRow).planQty"
            :min="0.001"
            :precision="3"
            class="w-full"
          />
        </template>
        <template v-else-if="column.key === 'receivedQty'">
          {{ fmtQty((record as ItemRow).receivedQty) }}
        </template>
        <template v-else-if="column.key === 'remark'">
          <Input
            v-model:value="(record as ItemRow).remark"
            placeholder="备注"
          />
        </template>
        <template v-else-if="column.key === 'operation'">
          <Button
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
      说明：创建后单号与明细行号不可修改；已收货的明细行不能修改或删除。
    </div>
  </Spin>
</template>
