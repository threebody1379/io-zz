<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WmsCoreZoneUpsertParams } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getWmsCoreWarehouseListApi,
  getWmsCoreZoneDetailApi,
  upsertWmsCoreZoneApi,
} from '#/api';

/** 编辑 ID（不传表示新增）；warehouseId 由仓库管理抽屉预填并固定 */
const props = defineProps<{
  id?: number;
  warehouseId?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const formRef = ref();

const form = reactive<{
  code?: string;
  id?: number;
  name?: string;
  remark?: string;
  status: EnableStatus;
  version?: number;
  warehouseId?: number;
}>({
  code: undefined,
  id: undefined,
  name: undefined,
  remark: undefined,
  status: 'ENABLE',
  version: undefined,
  warehouseId: undefined,
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入库区名称', trigger: 'blur' }],
  warehouseId: [
    { required: true, message: '请选择所属仓库', trigger: 'change' },
  ],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

function resetForm() {
  form.code = undefined;
  form.id = undefined;
  form.name = undefined;
  form.remark = undefined;
  form.status = 'ENABLE';
  form.version = undefined;
  form.warehouseId = props.warehouseId;
}

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsCoreZoneDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.name = detail.name;
      form.warehouseId = detail.warehouseId;
      form.remark = detail.remark;
      form.status = detail.status ?? 'ENABLE';
      form.version = detail.version;
    } catch {
      message.error('库区详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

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
    const params: WmsCoreZoneUpsertParams = {
      name: form.name as string,
      warehouseId: form.warehouseId as number,
      status: form.status,
    };
    if (isEdit.value && form.id) {
      params.id = form.id;
      params.version = form.version;
      if (form.remark?.trim()) {
        params.remark = form.remark.trim();
      } else {
        params.updateNullFields = ['remark'];
      }
    } else {
      if (form.code?.trim()) params.code = form.code.trim();
      if (form.remark?.trim()) params.remark = form.remark.trim();
    }
    await upsertWmsCoreZoneApi(params);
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
      <Form.Item label="库区编码" name="code">
        <Input
          v-model:value="form.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="库区名称" name="name">
        <Input v-model:value="form.name" placeholder="请输入库区名称" />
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
      <Form.Item label="状态" name="status">
        <Select v-model:value="form.status" :options="statusOptions" />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
