<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  CustomerDTO,
  MdmOrgDTO,
  SkuDTO,
  WmsCoreWarehouseDTO,
  WmsOutboundItemInput,
  WmsOutboundReceiverType,
  WmsOutboundStatus,
  WmsOutboundType,
  WmsOutboundUpsertParams,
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
  getMdmOrgListApi,
  getSkuListApi,
  getWmsCoreWarehouseListApi,
  getWmsOutboundDetailApi,
  getWmsOutboundReceiverTypeOptions,
  getWmsOutboundTypeOptions,
  upsertWmsOutboundApi,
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
  pickedQty?: number;
  checkedQty?: number;
  remark?: string;
}

const EDITABLE_STATUSES = new Set<WmsOutboundStatus>(['CREATED']);

const loading = ref(false);
const saving = ref(false);
const formRef = ref();
const isEdit = ref(false);
const status = ref<WmsOutboundStatus>();

const form = reactive<{
  code?: string;
  id?: number;
  outboundType?: WmsOutboundType;
  warehouseId?: number;
  sourceOrderNo?: string;
  receiverType?: WmsOutboundReceiverType;
  receiverId?: number;
  receiverName?: string;
  waveId?: number;
  consignee?: string;
  consigneePhone?: string;
  deliveryAddress?: string;
  planDate?: string;
  remark?: string;
  version?: number;
}>({
  code: undefined,
  id: undefined,
  outboundType: 'SALE',
  warehouseId: undefined,
  sourceOrderNo: undefined,
  receiverType: 'CUSTOMER',
  receiverId: undefined,
  receiverName: undefined,
  waveId: undefined,
  consignee: undefined,
  consigneePhone: undefined,
  deliveryAddress: undefined,
  planDate: undefined,
  remark: undefined,
  version: undefined,
});

const rows = ref<ItemRow[]>([]);
const removedItemIds = ref<number[]>([]);
let rowKey = 0;
let originalHadPlanDate = false;
let originalHadReceiver = false;
let originalHadWave = false;

const typeOptions = ref<{ code: string; name: string }[]>([]);
const receiverTypeOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const skuOptions = ref<
  { code?: string; label: string; name: string; value: number }[]
>([]);
const receiverOptions = ref<
  Record<WmsOutboundReceiverType, { label: string; value: number }[]>
>({
  CUSTOMER: [],
  DEPARTMENT: [],
  WAREHOUSE: [],
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  outboundType: [
    { required: true, message: '请选择出库类型', trigger: 'change' },
  ],
  warehouseId: [
    { required: true, message: '请选择出库仓库', trigger: 'change' },
  ],
  receiverType: [
    { required: true, message: '请选择收货方类型', trigger: 'change' },
  ],
};

const itemColumns: TableColumnsType = [
  { dataIndex: 'lineNo', key: 'lineNo', title: '行号', width: 60 },
  { dataIndex: 'skuId', key: 'skuId', title: 'SKU', minWidth: 320 },
  { dataIndex: 'batchNo', key: 'batchNo', title: '指定批次', width: 130 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '指定效期', width: 140 },
  { dataIndex: 'planQty', key: 'planQty', title: '计划数量', width: 130 },
  { dataIndex: 'pickedQty', key: 'pickedQty', title: '已拣', width: 100 },
  { dataIndex: 'checkedQty', key: 'checkedQty', title: '已复核', width: 100 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 140 },
  { key: 'operation', title: '操作', fixed: 'right', width: 70 },
];

const editable = computed(
  () => !status.value || EDITABLE_STATUSES.has(status.value),
);

const currentReceiverOptions = computed(() =>
  form.receiverType ? receiverOptions.value[form.receiverType] : [],
);

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function rowLocked(row: ItemRow) {
  return Number(row.pickedQty ?? 0) > 0 || Number(row.checkedQty ?? 0) > 0;
}

function resetForm() {
  form.code = undefined;
  form.id = undefined;
  form.outboundType = 'SALE';
  form.warehouseId = undefined;
  form.sourceOrderNo = undefined;
  form.receiverType = 'CUSTOMER';
  form.receiverId = undefined;
  form.receiverName = undefined;
  form.waveId = undefined;
  form.consignee = undefined;
  form.consigneePhone = undefined;
  form.deliveryAddress = undefined;
  form.planDate = undefined;
  form.remark = undefined;
  form.version = undefined;
  rows.value = [];
  removedItemIds.value = [];
  rowKey = 0;
  originalHadPlanDate = false;
  originalHadReceiver = false;
  originalHadWave = false;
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
    message.error('已拣货 / 复核的明细行不能删除');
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

function handleOutboundTypeChange(value: SelectValue) {
  if (isEdit.value) return;
  const type =
    typeof value === 'string' ? (value as WmsOutboundType) : undefined;
  form.receiverType = type === 'MATERIAL' ? 'DEPARTMENT' : 'CUSTOMER';
  form.receiverId = undefined;
  form.receiverName = undefined;
}

function handleReceiverTypeChange() {
  form.receiverId = undefined;
  form.receiverName = undefined;
}

function handleReceiverChange(value: SelectValue) {
  const receiverId = typeof value === 'number' ? value : undefined;
  form.receiverId = receiverId;
  form.receiverName = currentReceiverOptions.value.find(
    (item) => item.value === receiverId,
  )?.label;
}

async function loadCandidates() {
  const [types, receiverTypes, warehouses, skus, customers, departments] =
    await Promise.all([
      getWmsOutboundTypeOptions().catch(() => []),
      getWmsOutboundReceiverTypeOptions().catch(() => []),
      getWmsCoreWarehouseListApi({ status: 'ENABLE', limitSize: 500 }).catch(
        () => [] as WmsCoreWarehouseDTO[],
      ),
      getSkuListApi({ status: 'ENABLE', limitSize: 500 }).catch(
        () => [] as SkuDTO[],
      ),
      getCustomerListApi({ status: 'ENABLE', limitSize: 500 }).catch(
        () => [] as CustomerDTO[],
      ),
      getMdmOrgListApi({ status: 'ENABLE', limitSize: 500 }).catch(
        () => [] as MdmOrgDTO[],
      ),
    ]);
  typeOptions.value = types;
  receiverTypeOptions.value = receiverTypes;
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
  receiverOptions.value = {
    CUSTOMER: customers.map((item) => ({
      label: item.name || item.code || String(item.id),
      value: item.id,
    })),
    DEPARTMENT: departments.map((item) => ({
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
      const detail = await getWmsOutboundDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.outboundType = detail.outboundType ?? 'SALE';
      form.warehouseId = detail.warehouseId;
      form.sourceOrderNo = detail.sourceOrderNo;
      form.receiverType = detail.receiverType ?? 'CUSTOMER';
      form.receiverId = detail.receiverId;
      form.receiverName = detail.receiverName;
      form.waveId = detail.waveId;
      form.consignee = detail.consignee;
      form.deliveryAddress = detail.deliveryAddress;
      form.planDate = detail.planDate;
      form.remark = detail.remark;
      form.version = detail.version;
      status.value = detail.status;
      originalHadPlanDate = !!detail.planDate;
      originalHadReceiver =
        detail.receiverId !== undefined && detail.receiverId !== null;
      originalHadWave = detail.waveId !== undefined && detail.waveId !== null;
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
        pickedQty: item.pickedQty,
        checkedQty: item.checkedQty,
        remark: item.remark,
      }));
    } catch {
      message.error('出库单详情加载失败');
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
    message.error('当前状态不允许修改出库单');
    return false;
  }
  try {
    await formRef.value?.validate();
  } catch {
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
    const items: WmsOutboundItemInput[] = rows.value.map((row) => ({
      id: row.id,
      lineNo: row.lineNo,
      skuId: row.skuId as number,
      skuCode: row.skuCode,
      skuName: row.skuName,
      batchNo: row.batchNo?.trim() || undefined,
      expiryDate: row.expiryDate || undefined,
      planQty: row.planQty as number,
      remark: row.remark?.trim() || undefined,
    }));
    const params: WmsOutboundUpsertParams = {
      outboundType: form.outboundType,
      warehouseId: form.warehouseId,
      sourceOrderNo: form.sourceOrderNo?.trim() || undefined,
      receiverType: form.receiverType,
      receiverId: form.receiverId,
      receiverName: form.receiverName || '',
      waveId: form.waveId,
      consignee: form.consignee?.trim() || undefined,
      deliveryAddress: form.deliveryAddress?.trim() || undefined,
      planDate: form.planDate || undefined,
      remark: form.remark?.trim() || undefined,
      items,
    };
    // 电话为加密字段，编辑时接口只返回脱敏值，未重新输入则不回传
    if (form.consigneePhone) {
      params.consigneePhone = form.consigneePhone;
    }
    if (isEdit.value) {
      params.id = form.id;
      params.version = form.version;
      if (removedItemIds.value.length > 0) {
        params.removedItemIds = [...removedItemIds.value];
      }
      const nullFields: string[] = [];
      if (originalHadPlanDate && !form.planDate) nullFields.push('planDate');
      if (originalHadReceiver && !form.receiverId)
        nullFields.push('receiverId');
      if (originalHadWave && !form.waveId) nullFields.push('waveId');
      if (nullFields.length > 0) params.updateNullFields = nullFields;
    }
    await upsertWmsOutboundApi(params);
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
      message="当前状态不允许修改出库单"
      description="仅「已创建」状态可编辑；分配库存后请通过拣货 / 复核等动作推进。"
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
      <Form.Item v-if="isEdit" label="出库单号">
        <Input :value="form.code" disabled />
      </Form.Item>
      <Form.Item label="出库类型" name="outboundType">
        <Select
          v-model:value="form.outboundType"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择出库类型"
          @change="handleOutboundTypeChange"
        />
      </Form.Item>
      <Form.Item label="出库仓库" name="warehouseId">
        <Select
          v-model:value="form.warehouseId"
          :options="warehouseOptions"
          placeholder="请选择出库仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="来源单号" name="sourceOrderNo">
        <Input
          v-model:value="form.sourceOrderNo"
          placeholder="请输入销售订单 / 领料单等业务单号"
        />
      </Form.Item>
      <Form.Item label="收货方类型" name="receiverType">
        <Select
          v-model:value="form.receiverType"
          :options="
            receiverTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          @change="handleReceiverTypeChange"
        />
      </Form.Item>
      <Form.Item label="收货方" name="receiverId">
        <Select
          :key="form.receiverType"
          :options="currentReceiverOptions"
          :value="form.receiverId"
          allow-clear
          placeholder="可留空，按收货方类型选择客户 / 部门 / 仓库"
          show-search
          @change="handleReceiverChange"
        />
      </Form.Item>
      <Form.Item label="波次 ID" name="waveId">
        <InputNumber
          v-model:value="form.waveId"
          :min="1"
          class="w-full"
          placeholder="可留空，未进入波次拣货时不填"
        />
      </Form.Item>
      <Form.Item label="收货人" name="consignee">
        <Input v-model:value="form.consignee" placeholder="请输入收货人" />
      </Form.Item>
      <Form.Item label="收货人电话" name="consigneePhone">
        <Input
          v-model:value="form.consigneePhone"
          :placeholder="
            isEdit ? '留空表示不修改（接口返回为脱敏值）' : '请输入收货人电话'
          "
        />
      </Form.Item>
      <Form.Item label="收货地址" name="deliveryAddress">
        <Input
          v-model:value="form.deliveryAddress"
          placeholder="请输入收货地址"
        />
      </Form.Item>
      <Form.Item label="计划发货时间" name="planDate">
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
      :scroll="{ x: 1190 }"
      row-key="key"
      size="small"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'skuId'">
          <Select
            :disabled="rowLocked(record as ItemRow)"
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
            :disabled="rowLocked(record as ItemRow)"
            placeholder="留空由 FEFO 选型"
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
        <template v-else-if="column.key === 'pickedQty'">
          {{ fmtQty((record as ItemRow).pickedQty) }}
        </template>
        <template v-else-if="column.key === 'checkedQty'">
          {{ fmtQty((record as ItemRow).checkedQty) }}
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
      说明：创建后单号与明细行号不可修改；已拣货 / 复核的明细行不能修改或删除。
    </div>
  </Spin>
</template>
