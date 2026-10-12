<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, SkillContextItem, SkillDTO, SkillUpsertParams } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getSkillDetailApi, normalizeSkillContext, upsertSkillApi } from '#/api';

import SkillContextEditor from './context-editor.vue';

const props = defineProps<{
  /** 编辑时 ID，新增不传 */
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
  context: SkillContextItem[];
  description?: string;
  id?: number;
  name?: string;
  status?: EnableStatus;
}>({
  name: '',
  description: '',
  status: 'ENABLE',
  context: [],
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入技能名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.description = '';
  editForm.status = 'ENABLE';
  editForm.context = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail: SkillDTO = await getSkillDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.description = detail.description ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.context = (detail.context ?? []).map((item) => ({ ...item }));
    } catch {
      message.error('技能详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: SkillUpsertParams = {
      name: (editForm.name ?? '').trim(),
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      context: normalizeSkillContext(editForm.context),
      ...((editForm.description ?? '').trim()
        ? { description: (editForm.description ?? '').trim() }
        : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertSkillApi(params);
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
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="技能名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 网页搜索助手" />
      </Form.Item>
      <Form.Item label="技能描述" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :auto-size="{ minRows: 3, maxRows: 6 }"
          placeholder="技能的用途、能力说明"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
        />
      </Form.Item>
      <Form.Item label="上下文参数" name="context">
        <SkillContextEditor v-model="editForm.context" />
      </Form.Item>
    </Form>
  </Spin>
</template>
