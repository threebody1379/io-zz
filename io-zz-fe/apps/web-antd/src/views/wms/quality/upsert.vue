<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  SkuDTO,
  WmsCoreLpnDTO,
  WmsCoreWarehouseDTO,
  WmsQualitySourceType,
  WmsQualityTaskStatus,
  WmsQualityUpsertParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import {
  getSkuListApi,
  getWmsCoreLpnListApi,
  getWmsCoreWarehouseListApi,
  getWmsQualityDetailApi,
  getWmsQualitySourceOptions,
  upsertWmsQualityApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const loading = ref(false);
const saving = ref(false);
const formRef = ref();
const isEdit = ref(false);
let originalHadLpn = false;
let originalHadRemark = false;

const form = reactive<{
  checkQty?: number;
  code?: string;
  id?: number;
  lpnId?: number;
  remark?: string;
  skuCode?: string;
  skuId?: number;
  skuName?: string;
  sourceId?: number;
  sourceNo?: string;
  sourceType?: WmsQualitySourceType;
  status?: WmsQualityTaskStatus;
  version?: number;
  warehouseId?: number;
}>({
  checkQty: undefined,
  code: undefined,
  id: undefined,
  lpnId: undefined,
  remark: undefined,
  status: undefined,
  skuCode: undefined,
  skuId: undefined,
  skuName: undefined,
  sourceId: undefined,
  sourceNo: undefined,
  sourceType: 'IN_STOCK',
  version: undefined,
  warehouseId: undefined,
});

const sourceOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const lpnOptions = ref<{ label: string; value: number }[]>([]);
const skuOptions = ref<
  { code?: string; label: string; name: string; value: number }[]
>([]);

const rules = computed<Record<string, RuleObject | RuleObject[]>>(() => {
  const result: Record<string, RuleObject | RuleObject[]> = {
    sourceType: [
      { required: true, message: '请选择质检来源', trigger: 'change' },
    ],
    warehouseId: [
      { required: true, message: '请选择质检仓库', trigger: 'change' },
    ],
    checkQty: [
      { required: true, message: '请输入待检数量', trigger: 'blur' },
    ],
  };
  if (form.sourceType === 'IN_STOCK') {
    result.lpnId = [
      { required: true, message: '在库抽检必须绑定 LPN', trigger: 'change' },
    ];
  } else {
    result.skuId = [
      { required: true, message: '请选择质检 SKU', trigger: 'change' },
    ];
  }
  return result;
});

function resetForm() {
  form.checkQty = undefined;
  form.code = undefined;
  form.id = undefined;
  form.lpnId = undefined;
  form.remark = undefined;
  form.status = undefined;
  form.skuCode = undefined;
  form.skuId = undefined;
  form.skuName = undefined;
  form.sourceId = undefined;
  form.sourceNo = undefined;
  form.sourceType = 'IN_STOCK';
  form.version = undefined;
  form.warehouseId = undefined;
  originalHadLpn = false;
  originalHadRemark = false;
  isEdit.value = false;
}

function handleSourceTypeChange(value: SelectValue) {
  form.sourceType =
    typeof value === 'string' ? (value as WmsQualitySourceType) : undefined;
}

function handleWarehouseChange(value: SelectValue) {
  form.warehouseId = typeof value === 'number' ? value : undefined;
  form.lpnId = undefined;
}

function handleLpnChange(value: SelectValue) {
  const lpnId = typeof value === 'number' ? value : undefined;
  const lpn = lpnOptions.value.find((item) => item.value === lpnId);
  const detail = lpnOptions.value.length
    ? lpnDetailCache.get(lpnId as number)
    : undefined;
  form.lpnId = lpnId;
  if (detail) {
    form.skuId = detail.skuId;
    form.skuCode = detail.skuCode;
    form.skuName = detail.skuName;
  }
  if (form.sourceType === 'IN_STOCK') {
    form.sourceId = lpnId;
    form.sourceNo = detail?.code || lpn?.label?.split(' · ')[0];
  }
}

function handleSkuChange(value: SelectValue) {
  const skuId = typeof value === 'number' ? value : undefined;
  const sku = skuOptions.value.find((item) => item.value === skuId);
  form.skuId = skuId;
  form.skuCode = sku?.code;
  form.skuName = sku?.name;
}

const lpnDetailCache = new Map<number, WmsCoreLpnDTO>();

async function loadCandidates() {
  const [sources, warehouses, lpns, skus] = await Promise.all([
    getWmsQualitySourceOptions().catch(() => []),
    getWmsCoreWarehouseListApi({ limitSize: 500 }).catch(
      () => [] as WmsCoreWarehouseDTO[],
    ),
    getWmsCoreLpnListApi({ limitSize: 500 }).catch(
      () => [] as WmsCoreLpnDTO[],
    ),
    getSkuListApi({ status: 'ENABLE', limitSize: 500 }).catch(
      () => [] as SkuDTO[],
    ),
  ]);
  sourceOptions.value = sources;
  warehouseOptions.value = warehouses.map((item) => ({
    label: item.name || item.code || String(item.id),
    value: item.id,
  }));
  lpnDetailCache.clear();
  lpns.forEach((item) => lpnDetailCache.set(item.id, item));
  lpnOptions.value = lpns.map((item) => ({
    label: `${item.code || `LPN-${item.id}`} · ${item.skuName || item.skuCode || '-'} · 可用 ${Number(item.availableQty ?? 0).toFixed(3)}`,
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
      const detail = await getWmsQualityDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.sourceType = detail.sourceType;
      form.sourceId = detail.sourceId;
      form.sourceNo = detail.sourceNo;
      form.warehouseId = detail.warehouseId;
      form.lpnId = detail.lpnId;
      form.skuId = detail.skuId;
      form.skuCode = detail.skuCode;
      form.skuName = detail.skuName;
      form.checkQty = detail.checkQty;
      form.remark = detail.remark;
      form.status = detail.status;
      form.version = detail.version;
      originalHadLpn = detail.lpnId !== undefined && detail.lpnId !== null;
      originalHadRemark = !!detail.remark;
    } catch {
      message.error('质检任务详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

loadCandidates();

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  if (form.checkQty === undefined || form.checkQty <= 0) {
    message.error('待检数量必须大于 0');
    return false;
  }
  saving.value = true;
  try {
    const params: WmsQualityUpsertParams = {
      sourceType: form.sourceType,
      sourceId: form.sourceId,
      sourceNo: form.sourceNo?.trim() || undefined,
      warehouseId: form.warehouseId,
      lpnId: form.lpnId,
      skuId: form.skuId,
      skuCode: form.skuCode,
      skuName: form.skuName,
      checkQty: form.checkQty,
      remark: form.remark?.trim() || undefined,
    };
    if (isEdit.value) {
      params.id = form.id;
      params.version = form.version;
      const nullFields: string[] = [];
      if (originalHadLpn && !form.lpnId) nullFields.push('lpnId', 'lpnCode');
      if (originalHadRemark && !form.remark) nullFields.push('remark');
      if (nullFields.length > 0) params.updateNullFields = nullFields;
    }
    await upsertWmsQualityApi(params);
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
      v-if="isEdit && form.status && form.status !== 'PENDING'"
      class="mb-4"
      message="非待初检任务不可修改"
      :description="`当前流程状态为「${form.status}」，请使用质检处理动作推进流程。`"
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
      <Form.Item v-if="isEdit" label="任务号">
        <Input :value="form.code" disabled />
      </Form.Item>
      <Form.Item label="质检来源" name="sourceType">
        <Select
          :value="form.sourceType"
          :options="
            sourceOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择质检来源"
          @change="handleSourceTypeChange"
        />
      </Form.Item>
      <Form.Item label="质检仓库" name="warehouseId">
        <Select
          :value="form.warehouseId"
          :options="warehouseOptions"
          placeholder="请选择质检仓库"
          show-search
          @change="handleWarehouseChange"
        />
      </Form.Item>
      <Form.Item label="LPN" name="lpnId">
        <Select
          :value="form.lpnId"
          :options="lpnOptions"
          allow-clear
          placeholder="在库抽检必填；入库质检可在 LPN 生成后补录"
          show-search
          @change="handleLpnChange"
        />
      </Form.Item>
      <Form.Item label="SKU" name="skuId">
        <Select
          :value="form.skuId"
          :options="skuOptions"
          allow-clear
          :disabled="form.sourceType === 'IN_STOCK' && !!form.lpnId"
          placeholder="未绑定 LPN 时必填，绑定 LPN 后自动带出"
          show-search
          @change="handleSkuChange"
        />
      </Form.Item>
      <Form.Item label="来源 ID" name="sourceId">
        <InputNumber
          v-model:value="form.sourceId"
          :min="1"
          class="w-full"
          placeholder="入库单 ID / LPN ID 等"
        />
      </Form.Item>
      <Form.Item label="来源单号" name="sourceNo">
        <Input
          v-model:value="form.sourceNo"
          placeholder="写入时冗余快照，便于列表检索"
        />
      </Form.Item>
      <Form.Item label="待检数量" name="checkQty">
        <InputNumber
          v-model:value="form.checkQty"
          :min="0.001"
          :precision="3"
          class="w-full"
          placeholder="请输入待检数量"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
    <div class="text-xs text-text-tertiary">
      说明：任务号由发号器生成；不合格时按待检数量生成冻结单，冻结真值以冻结单为准。
    </div>
  </Spin>
</template>
