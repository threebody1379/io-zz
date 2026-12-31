<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  WmsCoreLocationType,
  WmsCoreLocationUpsertParams,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getWmsCoreLocationDetailApi,
  getWmsCoreLocationTypeOptions,
  getWmsCoreWarehouseListApi,
  getWmsCoreZoneListApi,
  upsertWmsCoreLocationApi,
} from '#/api';

/** 编辑 ID（不传表示新增）；warehouseId / zoneId 由仓库管理抽屉预填并固定 */
const props = defineProps<{
  id?: number;
  warehouseId?: number;
  zoneId?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const formRef = ref();

const form = reactive<{
  aisle?: string;
  capacityQty?: number;
  capacityVolume?: number;
  capacityWeight?: number;
  code?: string;
  id?: number;
  level?: string;
  name?: string;
  rack?: string;
  remark?: string;
  status: EnableStatus;
  type: WmsCoreLocationType;
  version?: number;
  warehouseId?: number;
  zoneId?: number;
}>({
  aisle: undefined,
  capacityQty: undefined,
  capacityVolume: undefined,
  capacityWeight: undefined,
  code: undefined,
  id: undefined,
  level: undefined,
  name: undefined,
  rack: undefined,
  remark: undefined,
  status: 'ENABLE',
  type: 'NORMAL',
  version: undefined,
  warehouseId: undefined,
  zoneId: undefined,
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入库位名称', trigger: 'blur' }],
  warehouseId: [
    { required: true, message: '请选择所属仓库', trigger: 'change' },
  ],
  type: [{ required: true, message: '请选择库位类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));
const typeOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const zoneOptions = ref<{ label: string; value: number }[]>([]);

function resetForm() {
  form.aisle = undefined;
  form.capacityQty = undefined;
  form.capacityVolume = undefined;
  form.capacityWeight = undefined;
  form.code = undefined;
  form.id = undefined;
  form.level = undefined;
  form.name = undefined;
  form.rack = undefined;
  form.remark = undefined;
  form.status = 'ENABLE';
  form.type = 'NORMAL';
  form.version = undefined;
  form.warehouseId = props.warehouseId;
  form.zoneId = props.zoneId;
}

/** 按仓库加载库区选项（库区须与库位同仓） */
function loadZones(warehouseId?: number) {
  if (!warehouseId) {
    zoneOptions.value = [];
    return;
  }
  getWmsCoreZoneListApi({ warehouseId, limitSize: 200 })
    .then((list) => {
      zoneOptions.value = (list ?? []).map((item) => ({
        label: item.name || item.code || String(item.id),
        value: item.id,
      }));
    })
    .catch(() => {
      zoneOptions.value = [];
    });
}

watch(
  () => form.warehouseId,
  (val) => {
    const current = form.zoneId;
    loadZones(val);
    if (
      current &&
      current !== props.zoneId &&
      !zoneOptions.value.some((item) => item.value === current)
    ) {
      form.zoneId = undefined;
    }
  },
);

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) {
      loadZones(props.warehouseId);
      return;
    }
    loading.value = true;
    try {
      const detail = await getWmsCoreLocationDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.name = detail.name;
      form.warehouseId = detail.warehouseId;
      form.zoneId = detail.zoneId;
      form.type = detail.type ?? 'NORMAL';
      form.aisle = detail.aisle;
      form.rack = detail.rack;
      form.level = detail.level;
      form.capacityQty = detail.capacityQty;
      form.capacityWeight = detail.capacityWeight;
      form.capacityVolume = detail.capacityVolume;
      form.remark = detail.remark;
      form.status = detail.status ?? 'ENABLE';
      form.version = detail.version;
      loadZones(form.warehouseId);
    } catch {
      message.error('库位详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsCoreLocationTypeOptions()
  .then((list) => {
    typeOptions.value = list.map((item) => ({
      code: item.code,
      name: item.name,
    }));
  })
  .catch(() => {
    typeOptions.value = [];
  });

getWmsCoreWarehouseListApi({ limitSize: 200 })
  .then((list) => {
    warehouseOptions.value = (list ?? []).map((item) => ({
      label: item.name || item.code || String(item.id),
      value: item.id,
    }));
  })
  .catch(() => {
    warehouseOptions.value = [];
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
    const params: WmsCoreLocationUpsertParams = {
      name: form.name as string,
      warehouseId: form.warehouseId as number,
      type: form.type,
      status: form.status,
      aisle: form.aisle?.trim() || undefined,
      rack: form.rack?.trim() || undefined,
      level: form.level?.trim() || undefined,
      zoneId: form.zoneId,
      capacityQty: form.capacityQty,
      capacityWeight: form.capacityWeight,
      capacityVolume: form.capacityVolume,
    };
    if (isEdit.value && form.id) {
      params.id = form.id;
      params.version = form.version;
      const nullFields: string[] = [];
      if (form.remark?.trim()) {
        params.remark = form.remark.trim();
      } else {
        nullFields.push('remark');
      }
      // updateById 忽略 null：这些字段清空时必须显式声明
      if (!form.zoneId) nullFields.push('zoneId');
      if (!form.capacityQty) nullFields.push('capacityQty');
      if (!form.capacityWeight) nullFields.push('capacityWeight');
      if (!form.capacityVolume) nullFields.push('capacityVolume');
      if (nullFields.length > 0) params.updateNullFields = nullFields;
    } else {
      if (form.code?.trim()) params.code = form.code.trim();
      if (form.remark?.trim()) params.remark = form.remark.trim();
    }
    await upsertWmsCoreLocationApi(params);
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
    <Form
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="form"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="库位编码" name="code">
        <Input
          v-model:value="form.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="库位名称" name="name">
        <Input v-model:value="form.name" placeholder="请输入库位名称" />
      </Form.Item>
      <Form.Item label="所属仓库" name="warehouseId">
        <Select
          v-model:value="form.warehouseId"
          :disabled="isEdit || warehouseId !== undefined"
          :options="warehouseOptions"
          placeholder="请选择仓库（创建后不可修改）"
          show-search
        />
      </Form.Item>
      <Form.Item label="库区" name="zoneId">
        <Select
          v-model:value="form.zoneId"
          :options="zoneOptions"
          allow-clear
          placeholder="请选择同仓库区（可选）"
          show-search
        />
      </Form.Item>
      <Form.Item label="库位类型" name="type">
        <Select
          v-model:value="form.type"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="巷道 / 货架 / 层">
        <div class="flex gap-2">
          <Input v-model:value="form.aisle" placeholder="巷道" />
          <Input v-model:value="form.rack" placeholder="货架" />
          <Input v-model:value="form.level" placeholder="层" />
        </div>
      </Form.Item>
      <Form.Item label="件数容量" name="capacityQty">
        <InputNumber
          v-model:value="form.capacityQty"
          :min="0"
          :precision="3"
          class="w-full"
          placeholder="空/0 表示不限"
        />
      </Form.Item>
      <Form.Item label="承重（kg）" name="capacityWeight">
        <InputNumber
          v-model:value="form.capacityWeight"
          :min="0"
          :precision="3"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="容积（cm³）" name="capacityVolume">
        <InputNumber
          v-model:value="form.capacityVolume"
          :min="0"
          :precision="3"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select v-model:value="form.status" :options="statusOptions" />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
