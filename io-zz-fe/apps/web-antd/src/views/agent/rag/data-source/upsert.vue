<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  KnowledgeDataSourceDTO,
  KnowledgeDataSourceType,
  KnowledgeDataSourceUpsertParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getKnowledgeDataSourceDetailApi,
  getKnowledgeDataSourceTypeOptions,
  upsertKnowledgeDataSourceApi,
} from '#/api';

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

const typeOptions = ref<{ label: string; value: KnowledgeDataSourceType }[]>([]);

const editForm = reactive<{
  code?: string;
  id?: number;
  name?: string;
  password?: string;
  status?: EnableStatus;
  type?: KnowledgeDataSourceType;
  url?: string;
  username?: string;
}>({
  name: '',
  code: '',
  type: 'QDRANT',
  url: '',
  username: '',
  password: '',
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = computed(() => ({
  name: [{ required: true, message: '请输入数据源名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  password: isEdit.value
    ? []
    : [{ required: true, message: '请输入连接密码', trigger: 'blur' }],
}));

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.type = 'QDRANT';
  editForm.url = '';
  editForm.username = '';
  editForm.password = '';
  editForm.status = 'ENABLE';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    getKnowledgeDataSourceTypeOptions()
      .then((options) => {
        typeOptions.value = options.map((item) => ({
          label: item.name,
          value: item.code as KnowledgeDataSourceType,
        }));
      })
      .catch(() => {
        typeOptions.value = [{ label: 'Qdrant', value: 'QDRANT' }];
      });
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail: KnowledgeDataSourceDTO = await getKnowledgeDataSourceDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.type = detail.type ?? 'QDRANT';
      editForm.url = detail.url ?? '';
      editForm.username = detail.username ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      // 密码为敏感字段，编辑时不回显，留空表示不修改
      editForm.password = '';
    } catch {
      message.error('数据源详情加载失败');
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
    const params: KnowledgeDataSourceUpsertParams = {
      name: (editForm.name ?? '').trim(),
      type: (editForm.type ?? 'QDRANT') as KnowledgeDataSourceType,
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      ...((editForm.code ?? '').trim() ? { code: (editForm.code ?? '').trim() } : {}),
      ...((editForm.url ?? '').trim() ? { url: (editForm.url ?? '').trim() } : {}),
      ...((editForm.username ?? '').trim()
        ? { username: (editForm.username ?? '').trim() }
        : {}),
      // 密码：新增必填；编辑时留空表示保持原密码不修改
      ...((editForm.password ?? '').trim() ? { password: (editForm.password ?? '').trim() } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertKnowledgeDataSourceApi(params);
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
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="数据源名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 默认向量库" />
      </Form.Item>
      <Form.Item label="数据源编码" name="code">
        <Input
          v-model:value="editForm.code"
          allow-clear
          placeholder="留空则新增时由后端自动生成"
          :disabled="isEdit"
        />
      </Form.Item>
      <Form.Item label="类型" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择类型"
          :options="typeOptions"
          :disabled="isEdit"
        />
      </Form.Item>
      <Form.Item label="访问地址" name="url">
        <Input v-model:value="editForm.url" allow-clear placeholder="如 http://localhost:6333" />
      </Form.Item>
      <Form.Item label="用户名" name="username">
        <Input v-model:value="editForm.username" allow-clear placeholder="连接用户名" />
      </Form.Item>
      <Form.Item :label="isEdit ? '连接密码' : '连接密码'" name="password">
        <Input.Password
          v-model:value="editForm.password"
          allow-clear
          :placeholder="isEdit ? '留空表示不修改原密码' : '请输入连接密码'"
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
    </Form>
  </Spin>
</template>
