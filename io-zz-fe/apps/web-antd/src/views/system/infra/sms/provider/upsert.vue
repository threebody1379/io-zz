<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  SmsProviderDTO,
  SmsProviderType,
  SmsProviderUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import {
  getSmsProviderDetailApi,
  getSmsProviderTypeOptions,
  upsertSmsProviderApi,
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
  accessKeyId?: string;
  accessKeySecret?: string;
  code?: string;
  endpoint?: string;
  failRate?: number;
  id?: number;
  name?: string;
  type?: SmsProviderType;
}>({
  name: '',
  code: '',
  type: undefined,
  failRate: undefined,
  accessKeyId: '',
  accessKeySecret: '',
  endpoint: '',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入配置名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入供应商编码', trigger: 'blur' }],
  type: [{ required: true, message: '请选择供应商类型', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);

/** 是否为 Mock 类型（展示失败率配置） */
const isMockType = computed(() => editForm.type === 'MOCK');
/** 是否为阿里云类型（展示 AccessKey 等凭据配置） */
const isAliyunType = computed(() => editForm.type === 'ALIYUN');

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.type = undefined;
  editForm.failRate = undefined;
  editForm.accessKeyId = '';
  editForm.accessKeySecret = '';
  editForm.endpoint = '';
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
      const detail: SmsProviderDTO = await getSmsProviderDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.type = detail.type;
      const config = detail.config ?? {};
      editForm.failRate = (config.failRate as number | undefined) ?? undefined;
      editForm.accessKeyId = (config.accessKeyId as string | undefined) ?? '';
      editForm.accessKeySecret = (config.accessKeySecret as string | undefined) ?? '';
      editForm.endpoint = (config.endpoint as string | undefined) ?? '';
    } catch {
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSmsProviderTypeOptions().then((options) => {
  typeOptions.value = options;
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
    // 按类型组装 config（仅携带当前类型所需字段）
    const config: Record<string, unknown> = {};
    if (editForm.type === 'MOCK') {
      if (editForm.failRate !== undefined) {
        config.failRate = editForm.failRate;
      }
    } else if (editForm.type === 'ALIYUN') {
      config.accessKeyId = trimText(editForm.accessKeyId) ?? '';
      config.accessKeySecret = trimText(editForm.accessKeySecret) ?? '';
      const endpoint = trimText(editForm.endpoint);
      if (endpoint) {
        config.endpoint = endpoint;
      }
    }
    const params: SmsProviderUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      type: editForm.type as SmsProviderType,
      config,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertSmsProviderApi(params);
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
    <!-- 功能说明 -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="短信供应商说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>供应商编码（code）唯一，短信模板通过编码引用；创建后编码不可变更。</li>
          <li>
            类型决定 Provider 实现与配置结构：MOCK（联调模拟，可配「模拟失败率」演练失败/重试链路）或 ALIYUN（阿里云短信，填写 AccessKey 凭据）。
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
      <Form.Item label="配置名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 默认短信服务" />
      </Form.Item>
      <Form.Item label="供应商编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="唯一编码，如 mock">
          <template v-if="isEdit" #extra>编码唯一且不可修改</template>
        </Input>
      </Form.Item>
      <Form.Item label="类型" name="type">
        <Select
          v-model:value="editForm.type"
          :disabled="isEdit"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
        <template v-if="isEdit" #extra>类型不可修改</template>
      </Form.Item>
      <Form.Item v-if="isMockType" label="模拟失败率" name="failRate">
        <InputNumber
          v-model:value="editForm.failRate"
          :max="100"
          :min="0"
          class="w-full"
          placeholder="0-100，留空表示始终发送成功"
        />
      </Form.Item>
      <template v-if="isAliyunType">
        <Form.Item label="AccessKey ID" name="accessKeyId">
          <Input v-model:value="editForm.accessKeyId" placeholder="AccessKey ID" />
        </Form.Item>
        <Form.Item label="AccessKey Secret" name="accessKeySecret">
          <Input
            v-model:value="editForm.accessKeySecret"
            placeholder="AccessKey Secret（敏感字段，建议加密落库）"
          />
        </Form.Item>
        <Form.Item label="服务接入点" name="endpoint">
          <Input v-model:value="editForm.endpoint" placeholder="可选，默认 dysmsapi.aliyuncs.com" />
        </Form.Item>
      </template>
    </Form>
  </Spin>
</template>
