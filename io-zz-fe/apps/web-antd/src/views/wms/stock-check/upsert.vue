<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  WmsStockCheckScopeType,
  WmsStockCheckStatus,
  WmsStockCheckType,
  WmsStockCheckUpsertParams,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getWmsCoreLocationListApi,
  getWmsCoreWarehouseListApi,
  getWmsCoreZoneListApi,
  getWmsStockCheckDetailApi,
  getWmsStockCheckScopeTypeOptions,
  getWmsStockCheckStatusOptions,
  getWmsStockCheckTypeOptions,
  upsertWmsStockCheckApi,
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
let originalHadScopeId = false;
let originalHadRemark = false;

const form = reactive<{
  checkType: WmsStockCheckType;
  code?: string;
  id?: number;
  remark?: string;
  scopeId?: number;
  scopeType: WmsStockCheckScopeType;
  status?: WmsStockCheckStatus;
  version?: number;
  warehouseId?: number;
}>({
  checkType: 'DYNAMIC',
  code: undefined,
  id: undefined,
  remark: undefined,
  scopeId: undefined,
  scopeType: 'WAREHOUSE',
  status: undefined,
  version: undefined,
  warehouseId: undefined,
});

const checkTypeOptions = ref<{ code: string; name: string }[]>([]);
const scopeTypeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const zoneOptions = ref<{ label: string; value: number }[]>([]);
const locationOptions = ref<{ label: string; value: number }[]>([]);

const rules = computed<Record<string, RuleObject | RuleObject[]>>(() => {
  const result: Record<string, RuleObject | RuleObject[]> = {
    warehouseId: [
      { required: true, message: '请选择盘点仓库', trigger: 'change' },
    ],
    checkType: [
      { required: true, message: '请选择盘点类型', trigger: 'change' },
    ],
    scopeType: [
      { required: true, message: '请选择盘点范围', trigger: 'change' },
    ],
  };
  if (form.scopeType !== 'WAREHOUSE') {
    result.scopeId = [
      { required: true, message: '请选择具体盘点范围', trigger: 'change' },
    ];
  }
  return result;
});

function resetForm() {
  form.checkType = 'DYNAMIC';
  form.code = undefined;
  form.id = undefined;
  form.remark = undefined;
  form.scopeId = undefined;
  form.scopeType = 'WAREHOUSE';
  form.status = undefined;
  form.version = undefined;
  form.warehouseId = undefined;
  zoneOptions.value = [];
  locationOptions.value = [];
  originalHadScopeId = false;
  originalHadRemark = false;
  isEdit.value = false;
}

async function loadScopeCandidates(warehouseId?: number) {
  if (!warehouseId) {
    zoneOptions.value = [];
    locationOptions.value = [];
    return;
  }
  const [zones, locations] = await Promise.all([
    getWmsCoreZoneListApi({
      limitSize: 500,
      status: 'ENABLE',
      warehouseId,
    }).catch(() => []),
    getWmsCoreLocationListApi({
      limitSize: 500,
      status: 'ENABLE',
      warehouseId,
    }).catch(() => []),
  ]);
  zoneOptions.value = zones.map((item) => ({
    label: item.name || item.code || String(item.id),
    value: item.id,
  }));
  locationOptions.value = locations.map((item) => ({
    label: `${item.code || `库位-${item.id}`}${item.name ? ` · ${item.name}` : ''}`,
    value: item.id,
  }));
}

function handleWarehouseChange(value: SelectValue) {
  form.warehouseId = typeof value === 'number' ? value : undefined;
  form.scopeId = undefined;
  loadScopeCandidates(form.warehouseId);
}

function handleCheckTypeChange(value: SelectValue) {
  form.checkType =
    typeof value === 'string' ? (value as WmsStockCheckType) : 'DYNAMIC';
}

function handleScopeTypeChange(value: SelectValue) {
  form.scopeType =
    typeof value === 'string' ? (value as WmsStockCheckScopeType) : 'WAREHOUSE';
  form.scopeId = undefined;
}

function handleScopeIdChange(value: SelectValue) {
  form.scopeId = typeof value === 'number' ? value : undefined;
}

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsStockCheckDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.checkType = detail.checkType ?? 'DYNAMIC';
      form.scopeType = detail.scopeType ?? 'WAREHOUSE';
      form.scopeId = detail.scopeId;
      form.warehouseId = detail.warehouseId;
      form.remark = detail.remark;
      form.status = detail.status;
      form.version = detail.version;
      originalHadScopeId =
        detail.scopeId !== undefined && detail.scopeId !== null;
      originalHadRemark = !!detail.remark;
      await loadScopeCandidates(form.warehouseId);
    } catch {
      message.error('盘点单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getWmsStockCheckTypeOptions()
    .then((list) => {
      checkTypeOptions.value = list;
    })
    .catch(() => {
      checkTypeOptions.value = [];
    });
  getWmsStockCheckScopeTypeOptions()
    .then((list) => {
      scopeTypeOptions.value = list;
    })
    .catch(() => {
      scopeTypeOptions.value = [];
    });
  getWmsStockCheckStatusOptions()
    .then((list) => {
      statusOptions.value = list;
    })
    .catch(() => {
      statusOptions.value = [];
    });
  getWmsCoreWarehouseListApi({ limitSize: 500, status: 'ENABLE' })
    .then((list) => {
      warehouseOptions.value = list.map((item) => ({
        label: item.name || item.code || String(item.id),
        value: item.id,
      }));
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
});

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: WmsStockCheckUpsertParams = {
      checkType: form.checkType,
      scopeType: form.scopeType,
      warehouseId: form.warehouseId,
      remark: form.remark?.trim() || undefined,
    };
    if (form.scopeType !== 'WAREHOUSE') {
      params.scopeId = form.scopeId;
    }
    if (isEdit.value) {
      params.id = form.id;
      params.version = form.version;
      const nullFields: string[] = [];
      if (originalHadScopeId && !params.scopeId) nullFields.push('scopeId');
      if (originalHadRemark && !params.remark) nullFields.push('remark');
      if (nullFields.length > 0) params.updateNullFields = nullFields;
    }
    await upsertWmsStockCheckApi(params);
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
      v-if="isEdit && form.status && form.status !== 'CREATED'"
      class="mb-4"
      message="非已创建状态不可修改"
      :description="`当前状态为「${statusOptions.find((item) => item.code === form.status)?.name ?? form.status}」，请使用盘点作业动作推进流程。`"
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
      <Form.Item v-if="isEdit" label="盘点单号">
        <Input :value="form.code" disabled />
      </Form.Item>
      <Form.Item label="盘点类型" name="checkType">
        <Select
          :value="form.checkType"
          :options="
            checkTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择盘点类型"
          @change="handleCheckTypeChange"
        />
      </Form.Item>
      <Form.Item label="盘点仓库" name="warehouseId">
        <Select
          :value="form.warehouseId"
          :options="warehouseOptions"
          placeholder="请选择盘点仓库"
          show-search
          @change="handleWarehouseChange"
        />
      </Form.Item>
      <Form.Item label="盘点范围" name="scopeType">
        <Select
          :value="form.scopeType"
          :options="
            scopeTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择盘点范围"
          @change="handleScopeTypeChange"
        />
      </Form.Item>
      <Form.Item v-if="form.scopeType === 'ZONE'" label="库区" name="scopeId">
        <Select
          :value="form.scopeId"
          :options="zoneOptions"
          placeholder="请选择库区"
          show-search
          @change="handleScopeIdChange"
        />
      </Form.Item>
      <Form.Item
        v-if="form.scopeType === 'LOCATION'"
        label="库位"
        name="scopeId"
      >
        <Select
          :value="form.scopeId"
          :options="locationOptions"
          placeholder="请选择库位"
          show-search
          @change="handleScopeIdChange"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
    <div class="text-xs text-text-tertiary">
      说明：盘点单号由后端发号器生成；全仓库存范围不指定具体库区 /
      库位，明细在生成动作中按在库 LPN 自动创建。
    </div>
  </Spin>
</template>
