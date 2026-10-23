<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import { getCategoryDetailApi, getCategoryStatusOptions, upsertCategoryApi } from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  id?: number;
  name: string;
  parentId?: number;
  idPath?: string;
  sort?: number;
  icon?: string;
  status?: EnableStatus;
}>({
  name: '',
  parentId: 0,
  idPath: ';0;',
  sort: 0,
  icon: '',
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.parentId = 0;
  editForm.idPath = ';0;';
  editForm.sort = 0;
  editForm.icon = '';
  editForm.status = 'ENABLE';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getCategoryDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.parentId = detail.parentId ?? 0;
      editForm.idPath = detail.idPath ?? ';0;';
      editForm.sort = detail.sort ?? 0;
      editForm.icon = detail.icon ?? '';
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCategoryStatusOptions().then((options) => {
  statusOptions.value = options;
});

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    await upsertCategoryApi({
      name: editForm.name,
      parentId: editForm.parentId,
      idPath: editForm.idPath,
      sort: editForm.sort,
      icon: editForm.icon,
      status: editForm.status as EnableStatus,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    });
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
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="分类说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>父级ID 为 0 表示顶级分类；祖先链 idPath 格式为 ;1;2;（含自身）。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="分类名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入分类名称" />
      </Form.Item>
      <Form.Item label="父级ID" name="parentId">
        <InputNumber v-model:value="editForm.parentId" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="祖先链" name="idPath">
        <Input v-model:value="editForm.idPath" placeholder=";0;" />
      </Form.Item>
      <Form.Item label="排序" name="sort">
        <InputNumber v-model:value="editForm.sort" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="图标" name="icon">
        <Input v-model:value="editForm.icon" placeholder="请输入图标标识" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
