<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CredentialDTO,
  CredentialUpsertParams,
  EnableStatus,
  VendorDTO,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getCredentialDetailApi, getVendorListApi, upsertCredentialApi } from '#/api';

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
  apiKey?: string;
  id?: number;
  name?: string;
  remark?: string;
  status?: EnableStatus;
  vendorId?: number;
}>({
  name: '',
  vendorId: undefined,
  remark: '',
  apiKey: '',
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入凭证名称', trigger: 'blur' }],
  vendorId: [{ required: true, message: '请选择所属厂商', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const vendorOptions = ref<{ label: string; value: number }[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.vendorId = undefined;
  editForm.remark = '';
  editForm.apiKey = '';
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
      const detail: CredentialDTO = await getCredentialDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.vendorId = detail.vendorId;
      editForm.remark = detail.remark ?? '';
      editForm.apiKey = '';
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('凭证详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getVendorListApi({}).then((list: VendorDTO[]) => {
  vendorOptions.value = list
    .filter((item) => item.id !== undefined)
    .map((item) => ({ label: item.name ?? item.code ?? '', value: item.id as number }));
});

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @description 凭证编码（code）由后端生成，前端不传；编辑时 id 必传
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
    const params: CredentialUpsertParams = {
      name: trimText(editForm.name) ?? '',
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      vendorId: editForm.vendorId,
      ...(trimText(editForm.remark) ? { remark: trimText(editForm.remark) } : {}),
      // 编辑时留空表示不修改 API Key
      ...(trimText(editForm.apiKey) ? { apiKey: trimText(editForm.apiKey) } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertCredentialApi(params);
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
      message="LLM 凭证说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>凭证编码（code）由后端自动生成，无需填写。</li>
          <li>
            凭证（credential）需归属一个「模型厂商（vendor）」，并配置单一 API Key。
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
      <Form.Item label="凭证名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 OpenAI" />
      </Form.Item>
      <Form.Item label="所属厂商" name="vendorId">
        <Select
          v-model:value="editForm.vendorId"
          placeholder="请选择所属模型厂商"
          :options="vendorOptions"
        />
      </Form.Item>
      <Form.Item label="API Key" name="apiKey">
        <Input
          v-model:value="editForm.apiKey"
          :type="isEdit ? 'text' : 'password'"
          placeholder="编辑时留空表示不修改"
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
      <Form.Item label="备注" name="remark">
        <Input v-model:value="editForm.remark" placeholder="备注信息（可选）" />
      </Form.Item>
    </Form>
  </Spin>
</template>
