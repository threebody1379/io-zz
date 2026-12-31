<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  WmsCoreWarehouseType,
  WmsCoreWarehouseUpsertParams,
} from '#/api';

import type { RegionValue } from '#/components/region-picker/RegionPicker.vue';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getWmsCoreWarehouseDetailApi,
  getWmsCoreWarehouseTypeOptions,
  upsertWmsCoreWarehouseApi,
} from '#/api';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';

/** 编辑 ID（不传表示新增） */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const formRef = ref();

const form = reactive<{
  address?: string;
  code?: string;
  contactName?: string;
  contactPhone?: string;
  id?: number;
  name?: string;
  region: RegionValue;
  remark?: string;
  status: EnableStatus;
  type: WmsCoreWarehouseType;
  version?: number;
}>({
  address: undefined,
  code: undefined,
  contactName: undefined,
  contactPhone: undefined,
  id: undefined,
  name: undefined,
  region: {},
  remark: undefined,
  status: 'ENABLE',
  type: 'SELF',
  version: undefined,
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入仓库名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择仓库类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));

function resetForm() {
  form.address = undefined;
  form.code = undefined;
  form.contactName = undefined;
  form.contactPhone = undefined;
  form.id = undefined;
  form.name = undefined;
  form.region = {};
  form.remark = undefined;
  form.status = 'ENABLE';
  form.type = 'SELF';
  form.version = undefined;
}

/**
 * 省市区为 Cascader 组合控件，Form 校验无法覆盖，提交前手动校验。
 * 选填：整体不填可以保存；一旦填写必须选到区/县。
 */
function validateRegion(): boolean {
  const { province, city, district } = form.region;
  if (!province && !city && !district) return true;
  if (!province || !city || !district) {
    message.error('请选择完整的省 / 市 / 区(县)');
    return false;
  }
  return true;
}

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsCoreWarehouseDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code;
      form.name = detail.name;
      form.type = detail.type ?? 'SELF';
      // 仓库表只存名称、不存区划编码，公共组件按名称回退回填
      form.region = {
        province: detail.province || undefined,
        city: detail.city || undefined,
        district: detail.district || undefined,
      };
      form.address = detail.address;
      form.contactName = detail.contactName;
      // 联系电话由后端掩码展示，不回传掩码值，避免覆盖原值
      form.contactPhone = undefined;
      form.remark = detail.remark;
      form.status = detail.status ?? 'ENABLE';
      form.version = detail.version;
    } catch {
      message.error('仓库详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsCoreWarehouseTypeOptions()
  .then((list) => {
    typeOptions.value = list.map((item) => ({
      code: item.code,
      name: item.name,
    }));
  })
  .catch(() => {
    typeOptions.value = [];
  });

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  if (!validateRegion()) return false;
  saving.value = true;
  try {
    const params: WmsCoreWarehouseUpsertParams = {
      name: form.name as string,
      type: form.type,
      status: form.status,
      province: form.region.province ?? '',
      city: form.region.city ?? '',
      district: form.region.district ?? '',
      address: form.address?.trim() || undefined,
      contactName: form.contactName?.trim() || undefined,
    };
    if (isEdit.value && form.id) {
      params.id = form.id;
      params.version = form.version;
      if (form.contactPhone?.trim())
        params.contactPhone = form.contactPhone.trim();
      if (form.remark?.trim()) {
        params.remark = form.remark.trim();
      } else {
        params.updateNullFields = ['remark'];
      }
    } else {
      if (form.code?.trim()) params.code = form.code.trim();
      if (form.contactPhone?.trim())
        params.contactPhone = form.contactPhone.trim();
      if (form.remark?.trim()) params.remark = form.remark.trim();
    }
    await upsertWmsCoreWarehouseApi(params);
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
      <Form.Item label="仓库编码" name="code">
        <Input
          v-model:value="form.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="仓库名称" name="name">
        <Input v-model:value="form.name" placeholder="请输入仓库名称" />
      </Form.Item>
      <Form.Item label="仓库类型" name="type">
        <Select
          v-model:value="form.type"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择仓库类型"
        />
      </Form.Item>
      <Form.Item label="省 / 市 / 区">
        <RegionPicker v-model="form.region" :with-town="false" />
        <div class="mt-1 text-xs text-text-tertiary">
          选填；仓库仅保存省 / 市 / 区(县)名称，需选到区/县一级
        </div>
      </Form.Item>
      <Form.Item label="详细地址" name="address">
        <Input v-model:value="form.address" placeholder="请输入详细地址" />
      </Form.Item>
      <Form.Item label="联系人" name="contactName">
        <Input v-model:value="form.contactName" placeholder="请输入联系人" />
      </Form.Item>
      <Form.Item label="联系电话" name="contactPhone">
        <Input
          v-model:value="form.contactPhone"
          :placeholder="
            isEdit ? '留空表示不修改（详情展示为掩码）' : '请输入联系电话'
          "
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
