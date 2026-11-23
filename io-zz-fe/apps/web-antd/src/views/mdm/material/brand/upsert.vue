<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { BrandUpsertParams, EnableStatus, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getBrandDetailApi,
  getBrandStatusOptions,
  upsertBrandApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const detailReady = ref(true);
const formRef = ref();
const originalRemark = ref<string | undefined>(undefined);

const form = reactive<{
  code?: string;
  id?: number;
  name: string;
  remark?: string;
  status?: EnableStatus;
  version?: number;
}>({
  id: undefined,
  code: undefined,
  name: '',
  remark: undefined,
  status: 'ENABLE',
  version: undefined,
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入品牌名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  form.id = undefined;
  form.code = undefined;
  form.name = '';
  form.remark = undefined;
  form.status = 'ENABLE';
  form.version = undefined;
  originalRemark.value = undefined;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    detailReady.value = true;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getBrandDetailApi(id as number);
      form.id = detail.id;
      form.code = detail.code || undefined;
      form.name = detail.name;
      form.remark = detail.remark || undefined;
      form.status = detail.status ?? 'ENABLE';
      form.version = detail.version;
      originalRemark.value = detail.remark || undefined;
    } catch {
      detailReady.value = false;
      message.error('品牌详情加载失败，暂不能保存');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getBrandStatusOptions().then((options) => {
  statusOptions.value = options;
});

async function submit(): Promise<boolean> {
  if (isEdit.value && !detailReady.value) {
    message.error('品牌详情加载失败，暂不能保存');
    return false;
  }
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: BrandUpsertParams = {
      name: form.name.trim(),
      status: form.status ?? 'ENABLE',
    };
    if (isEdit.value && form.id) {
      params.id = form.id;
      params.version = form.version;
      if (originalRemark.value && !form.remark?.trim()) {
        params.updateNullFields = ['remark'];
      }
    } else if (form.code?.trim()) {
      params.code = form.code.trim();
    }
    if (form.remark?.trim()) {
      params.remark = form.remark.trim();
    }
    await upsertBrandApi(params);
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
      <Form.Item label="品牌编码" name="code">
        <Input
          v-model:value="form.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="品牌名称" name="name">
        <Input v-model:value="form.name" placeholder="请输入品牌名称" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="form.status"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
