<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  ProviderModelDTO,
  ProviderModelFeature,
  ProviderModelType,
  ProviderModelUpsertParams,
  RemoteModel,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Button, Checkbox, Form, Input, InputNumber, message, Select, Space, Spin } from 'ant-design-vue';

import {
  getProviderModelDetailApi,
  getProviderModelFeatureOptions,
  getProviderModelTypeOptions,
  getCredentialRemoteModelsApi,
  upsertProviderModelApi,
} from '#/api';

const props = defineProps<{
  /** 所属凭证 ID */
  credentialId?: number;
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

const trimText = (value?: string) => value?.trim() || undefined;

const editForm = reactive<{
  code?: string;
  defaultTemperature?: number;
  defaultTopP?: number;
  features?: ProviderModelFeature[];
  id?: number;
  maxContextTokens?: number;
  name?: string;
  weight?: number;
  status?: EnableStatus;
  type?: ProviderModelType;
}>({
  code: '',
  name: '',
  type: undefined,
  defaultTemperature: undefined,
  defaultTopP: undefined,
  maxContextTokens: undefined,
  weight: undefined,
  status: 'ENABLE',
  features: [],
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入模型编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入模型名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择模型类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 远端模型（从凭证真实 API 拉取，用于一键录入 code / name） */
const remoteModels = ref<RemoteModel[]>([]);
const remoteLoading = ref(false);
const remoteSelected = ref<string>();

async function fetchRemoteModels() {
  if (props.credentialId === undefined) {
    message.error('缺少凭证 ID');
    return;
  }
  remoteLoading.value = true;
  try {
    remoteModels.value = await getCredentialRemoteModelsApi(props.credentialId);
    if (!remoteModels.value.length) {
      message.info('未从凭证拉取到可用模型');
    }
  } catch {
    remoteModels.value = [];
  } finally {
    remoteLoading.value = false;
  }
}

function onRemotePicked(value: unknown) {
  const picked = remoteModels.value.find((item) => item.code === value);
  if (picked) {
    editForm.code = picked.code ?? '';
    editForm.name = picked.name ?? picked.code ?? '';
  }
}

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.type = undefined;
  editForm.defaultTemperature = undefined;
  editForm.defaultTopP = undefined;
  editForm.maxContextTokens = undefined;
  editForm.weight = undefined;
  editForm.status = 'ENABLE';
  editForm.features = [];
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
      const detail: ProviderModelDTO = await getProviderModelDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code ?? '';
      editForm.name = detail.name ?? '';
      editForm.type = detail.type;
      editForm.defaultTemperature = detail.defaultTemperature;
      editForm.defaultTopP = detail.defaultTopP;
      editForm.maxContextTokens = detail.maxContextTokens;
      editForm.weight = detail.weight;
      editForm.status = detail.status ?? 'ENABLE';
      editForm.features = detail.features ?? [];
    } catch {
      message.error('模型详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getProviderModelTypeOptions().then((options) => {
  typeOptions.value = options;
});
getProviderModelFeatureOptions().then((options) => {
  featureOptions.value = options;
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
    const credentialId = props.credentialId;
    if (credentialId === undefined) {
      message.error('缺少凭证 ID');
      return false;
    }
    const params: ProviderModelUpsertParams = {
      credentialId,
      code: trimText(editForm.code) ?? '',
      name: trimText(editForm.name) ?? '',
      type: editForm.type as ProviderModelType,
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      ...(editForm.defaultTemperature !== undefined
        ? { defaultTemperature: editForm.defaultTemperature }
        : {}),
      ...(editForm.defaultTopP !== undefined ? { defaultTopP: editForm.defaultTopP } : {}),
      ...(editForm.maxContextTokens !== undefined
        ? { maxContextTokens: editForm.maxContextTokens }
        : {}),
      ...(editForm.weight !== undefined ? { weight: editForm.weight } : {}),
      ...((editForm.features?.length ?? 0) > 0
        ? { features: editForm.features as ProviderModelFeature[] }
        : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertProviderModelApi(params);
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
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item label="远端模型">
        <Space>
          <!-- 宽度定在包裹 div 上：antd 无层样式会覆盖 Select 上的 w-*，
               且可搜索 Select 在输入（已选项不渲染）时会塌缩变窄 -->
          <div class="w-80">
            <Select
              v-model:value="remoteSelected"
              allow-clear
              :loading="remoteLoading"
              option-filter-prop="label"
              :options="
                remoteModels.map((item) => ({
                  label: item.name ? `${item.name}（${item.code}）` : item.code,
                  value: item.code,
                }))
              "
              placeholder="先拉取再选择"
              show-search
              @change="onRemotePicked"
            />
          </div>
          <Button :loading="remoteLoading" @click="fetchRemoteModels">
            从凭证拉取
          </Button>
        </Space>
      </Form.Item>
      <Form.Item label="模型编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="如 gpt-4o">
          <template v-if="isEdit" #extra>编码唯一且不可修改</template>
        </Input>
      </Form.Item>
      <Form.Item label="模型名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 GPT-4o" />
      </Form.Item>
      <Form.Item label="类型" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择模型类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      <Form.Item label="默认温度" name="defaultTemperature">
        <InputNumber
          v-model:value="editForm.defaultTemperature"
          :max="2"
          :min="0"
          :step="0.1"
          class="w-full"
          placeholder="如 0.7"
        />
      </Form.Item>
      <Form.Item label="默认 Top-P" name="defaultTopP">
        <InputNumber
          v-model:value="editForm.defaultTopP"
          :max="1"
          :min="0"
          :step="0.05"
          class="w-full"
          placeholder="如 0.9"
        />
      </Form.Item>
      <Form.Item label="最大上下文" name="maxContextTokens">
        <InputNumber
          v-model:value="editForm.maxContextTokens"
          :min="0"
          class="w-full"
          placeholder="如 128000（tokens）"
        />
      </Form.Item>
      <Form.Item label="权重" name="weight">
        <InputNumber v-model:value="editForm.weight" :min="0" class="w-full" placeholder="可选" />
      </Form.Item>
      <Form.Item label="能力特性" name="features">
        <Checkbox.Group
          v-model:value="editForm.features"
          :options="featureOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>