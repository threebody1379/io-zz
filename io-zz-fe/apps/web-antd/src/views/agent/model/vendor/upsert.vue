<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  VendorDTO,
  VendorProtocolType,
  VendorUpsertParams,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getVendorDetailApi,
  getVendorProtocolTypeOptions,
  upsertVendorApi,
} from '#/api';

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

const trimText = (value?: string) => value?.trim() || undefined;

const editForm = reactive<{
  baseUrl?: string;
  chatPath?: string;
  code?: string;
  embeddingPath?: string;
  id?: number;
  modelsPath?: string;
  name?: string;
  protocolType?: VendorProtocolType;
  status?: EnableStatus;
  website?: string;
}>({
  name: '',
  code: '',
  baseUrl: '',
  modelsPath: '',
  chatPath: '',
  embeddingPath: '',
  website: '',
  protocolType: undefined,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入厂商名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入厂商编码', trigger: 'blur' }],
  baseUrl: [{ required: true, message: '请输入基础接口地址', trigger: 'blur' }],
  protocolType: [{ required: true, message: '请选择协议类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const protocolTypeOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.baseUrl = '';
  editForm.modelsPath = '';
  editForm.chatPath = '';
  editForm.embeddingPath = '';
  editForm.website = '';
  editForm.protocolType = undefined;
  editForm.status = 'ENABLE';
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
      const detail: VendorDTO = await getVendorDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.baseUrl = detail.baseUrl ?? '';
      editForm.modelsPath = detail.modelsPath ?? '';
      editForm.chatPath = detail.chatPath ?? '';
      editForm.embeddingPath = detail.embeddingPath ?? '';
      editForm.website = detail.website ?? '';
      editForm.protocolType = detail.protocolType;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('厂商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getVendorProtocolTypeOptions().then((options) => {
  protocolTypeOptions.value = options;
});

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
    const params: VendorUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      baseUrl: trimText(editForm.baseUrl) ?? '',
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      protocolType: editForm.protocolType as VendorProtocolType,
      ...(trimText(editForm.modelsPath)
        ? { modelsPath: trimText(editForm.modelsPath) }
        : {}),
      ...(trimText(editForm.chatPath) ? { chatPath: trimText(editForm.chatPath) } : {}),
      ...(trimText(editForm.embeddingPath)
        ? { embeddingPath: trimText(editForm.embeddingPath) }
        : {}),
      ...(trimText(editForm.website) ? { website: trimText(editForm.website) } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertVendorApi(params);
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
      message="模型厂商说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>厂商编码（code）唯一，创建后编码不可变更。</li>
          <li>
            厂商是 LLM 服务商元信息（协议类型 / 基础接口地址与各类子路径 / 官网）；凭证（credential）与模型（model）在厂商下从属维护。
          </li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item label="厂商名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 OpenAI" />
      </Form.Item>
      <Form.Item label="厂商编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="唯一编码，如 openai">
          <template v-if="isEdit" #extra>编码唯一且不可修改</template>
        </Input>
      </Form.Item>
      <Form.Item label="协议类型" name="protocolType">
        <Select
          v-model:value="editForm.protocolType"
          placeholder="请选择协议类型"
          :options="protocolTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="基础接口地址" name="baseUrl">
        <Input
          v-model:value="editForm.baseUrl"
          placeholder="如 https://dashscope.aliyuncs.com/compatible-mode/v1"
        />
      </Form.Item>
      <Form.Item label="模型列表路径" name="modelsPath">
        <Input v-model:value="editForm.modelsPath" placeholder="如 /models（可选，留空用协议默认值）" />
      </Form.Item>
      <Form.Item label="对话路径" name="chatPath">
        <Input
          v-model:value="editForm.chatPath"
          placeholder="如 /chat/completions（可选，留空用协议默认值）"
        />
      </Form.Item>
      <Form.Item label="Embedding 路径" name="embeddingPath">
        <Input
          v-model:value="editForm.embeddingPath"
          placeholder="如 /embeddings（火山多模态为 /embeddings/multimodal；留空用协议默认值）"
        />
      </Form.Item>
      <Form.Item label="官网地址" name="website">
        <Input v-model:value="editForm.website" placeholder="厂商官网（可选）" />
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
