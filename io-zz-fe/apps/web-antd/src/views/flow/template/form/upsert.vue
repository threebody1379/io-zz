<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { FormItem, FormStatus, FormUpsertParams, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getFormDetailApi, getFormStatusOptions, upsertFormApi } from '#/api';

/** 编辑时的表单 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  code?: string;
  description?: string;
  id?: number;
  name: string;
  status?: FormStatus;
}>({
  code: '',
  description: '',
  name: '',
  status: 'DRAFT',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入表单名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 表单状态下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);

/** 编辑时缓存原始 items（表单输入项），保存基础信息时回传以免清空设计 */
const existingItems = ref<FormItem[]>([]);
/** 编辑时缓存原始 props（表单额外属性/全局配置），保存基础信息时回传以免清空设计 */
const existingProps = ref<null | Record<string, unknown>>(null);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.description = '';
  editForm.status = 'DRAFT';
  existingItems.value = [];
  existingProps.value = null;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 新增模式无需回填
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getFormDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code ?? '';
      editForm.name = detail.name ?? '';
      editForm.description = detail.description ?? '';
      editForm.status = detail.status ?? 'DRAFT';
      // 缓存原 items/props（设计产物），保存时回传，避免编辑基础信息清空已设计内容
      existingItems.value = detail.items ?? [];
      existingProps.value = detail.props ?? null;
    } catch {
      message.error('表单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getFormStatusOptions().then((options) => {
  statusOptions.value = options;
});

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  saving.value = true;
  try {
    const params: FormUpsertParams = {
      description: editForm.description || undefined,
      name: editForm.name,
      status: editForm.status as FormStatus,
    };
    // 编码：仅新增且用户填写时透传（后端亦会自动生成）；编辑模式禁用、不回传
    if (!isEdit.value && editForm.code) {
      params.code = editForm.code;
    }
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
      // 保留已有的设计产物，避免编辑基础信息时清空
      params.items = existingItems.value;
      params.props = existingProps.value;
    }
    await upsertFormApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 4 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 20 }"
    >
      <Form.Item label="表单名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入表单名称" />
      </Form.Item>
      <Form.Item label="表单编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :auto-size="{ minRows: 2, maxRows: 4 }"
          placeholder="请输入表单说明"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
