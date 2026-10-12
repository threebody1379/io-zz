<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  KnowledgeDataSourceDTO,
  KnowledgeDTO,
  KnowledgeUpsertParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getCredentialListApi, getKnowledgeDataSourceListApi, getKnowledgeDetailApi, upsertKnowledgeApi } from '#/api';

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

/** 数据源下拉 */
const dataSourceOptions = ref<{ label: string; value: number }[]>([]);

const editForm = reactive<{
  code?: string;
  credentialCode?: string;
  description?: string;
  id?: number;
  knowledgeDataSourceId?: number;
  modelCode?: string;
  name?: string;
  status?: EnableStatus;
  tags?: string[];
}>({
  name: '',
  code: '',
  description: '',
  status: 'ENABLE',
  knowledgeDataSourceId: undefined,
  credentialCode: undefined,
  modelCode: undefined,
  tags: [],
});

/** 凭证下拉（值取 code），并缓存各凭证下的嵌入模型用于向量模型级联 */
const credentialOptions = ref<{ label: string; value: string }[]>([]);
const credentialModelsMap = ref<Map<string, { label: string; value: string }[]>>(new Map());
const modelOptions = computed(() => credentialModelsMap.value.get(editForm.credentialCode ?? '') ?? []);

/** 加载凭证及其下嵌入模型，构建级联选项 */
function loadCredentials() {
  getCredentialListApi({ needModels: true })
    .then((list) => {
      credentialOptions.value = list.map((item) => ({
        label: item.name ?? item.code ?? '',
        value: item.code ?? '',
      }));
      const map = new Map<string, { label: string; value: string }[]>();
      for (const item of list) {
        if (!item.code) {
          continue;
        }
        const models = (item.models ?? [])
          .filter((m) => m.type === 'EMBEDDING')
          .map((m) => ({ label: m.name ?? m.code ?? '', value: m.code ?? '' }));
        map.set(item.code, models);
      }
      credentialModelsMap.value = map;
    })
    .catch(() => {
      credentialOptions.value = [];
    });
}

/** 切换凭证时清空已选向量模型（模型随凭证级联变化） */
function onCredentialChange() {
  editForm.modelCode = undefined;
}

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入知识库名称', trigger: 'blur' }],
  knowledgeDataSourceId: [{ required: true, message: '请选择数据源', trigger: 'change' }],
  credentialCode: [{ required: true, message: '请选择嵌入模型凭证', trigger: 'change' }],
  modelCode: [{ required: true, message: '请选择向量模型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.description = '';
  editForm.status = 'ENABLE';
  editForm.knowledgeDataSourceId = undefined;
  editForm.credentialCode = undefined;
  editForm.modelCode = undefined;
  editForm.tags = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 并发加载候选数据源，失败不阻塞主流程
    getKnowledgeDataSourceListApi()
      .then((list: KnowledgeDataSourceDTO[]) => {
        dataSourceOptions.value = list.map((item) => ({
          label: item.name ?? `（${item.id}）`,
          value: item.id,
        }));
      })
      .catch(() => {
        dataSourceOptions.value = [];
      });
    loadCredentials();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail: KnowledgeDTO = await getKnowledgeDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.description = detail.description ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.knowledgeDataSourceId = detail.knowledgeDataSourceId;
      editForm.credentialCode = detail.credentialCode;
      editForm.modelCode = detail.modelCode;
      editForm.tags = (detail.tags ?? []).map((item) => item);
    } catch {
      message.error('知识库详情加载失败');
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
    const params: KnowledgeUpsertParams = {
      name: (editForm.name ?? '').trim(),
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      ...((editForm.description ?? '').trim()
        ? { description: (editForm.description ?? '').trim() }
        : {}),
      ...(editForm.knowledgeDataSourceId !== undefined
        ? { knowledgeDataSourceId: editForm.knowledgeDataSourceId }
        : {}),
      ...(editForm.credentialCode ? { credentialCode: editForm.credentialCode } : {}),
      ...(editForm.modelCode ? { modelCode: editForm.modelCode } : {}),
      ...(editForm.tags?.length ? { tags: editForm.tags } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertKnowledgeApi(params);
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
      <Form.Item label="知识库名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 产品知识库" />
      </Form.Item>
      <Form.Item label="知识库编码" name="code">
        <Input
          v-model:value="editForm.code"
          allow-clear
          placeholder="留空则新增时由后端自动生成"
          :disabled="isEdit"
        />
      </Form.Item>
      <Form.Item label="数据源" name="knowledgeDataSourceId">
        <Select
          v-model:value="editForm.knowledgeDataSourceId"
          allow-clear
          placeholder="请选择关联的数据源"
          :loading="!dataSourceOptions.length && loading"
          :options="dataSourceOptions"
        />
      </Form.Item>
      <Form.Item label="嵌入模型凭证" name="credentialCode">
        <Select
          v-model:value="editForm.credentialCode"
          allow-clear
          placeholder="请选择向量嵌入凭证"
          :options="credentialOptions"
          @change="onCredentialChange"
        />
      </Form.Item>
      <Form.Item label="向量模型" name="modelCode">
        <Select
          v-model:value="editForm.modelCode"
          allow-clear
          :disabled="!editForm.credentialCode"
          placeholder="留空则使用凭证下默认向量模型"
          :options="modelOptions"
        />
      </Form.Item>
      <Form.Item label="标签" name="tags">
        <Select
          v-model:value="editForm.tags"
          allow-clear
          mode="tags"
          placeholder="输入后回车添加标签"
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
      <Form.Item label="描述" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :auto-size="{ minRows: 3, maxRows: 6 }"
          placeholder="知识库的用途、范围说明"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
