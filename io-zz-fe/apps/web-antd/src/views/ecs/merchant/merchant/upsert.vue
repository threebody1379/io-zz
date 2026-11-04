<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MerchantAttachmentInput,
  MerchantType,
  MerchantUpsertParams,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getMerchantDetailApi,
  getMerchantStatusOptions,
  getMerchantWebOptionsApi,
  upsertMerchantApi,
} from '#/api';

import MerchantAttachmentManager from './MerchantAttachmentManager.vue';

/** 编辑时的商户 ID，不传或为空表示新增 */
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
  attachments: MerchantAttachmentInput[];
  code?: string;
  contactName?: string;
  description?: string;
  id?: number;
  name: string;
  phone?: string;
  priority: number;
  status: EnableStatus;
  type?: MerchantType;
}>({
  attachments: [],
  name: '',
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入商户名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 下拉字典 */
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const usageOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.type = undefined;
  editForm.contactName = undefined;
  editForm.phone = undefined;
  editForm.description = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  editForm.attachments = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getMerchantDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.type = detail.type;
      editForm.contactName = detail.contactName || undefined;
      editForm.phone = detail.phone || undefined;
      editForm.description = detail.description || undefined;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
      editForm.attachments = (detail.attachments ?? []).map((a) => ({
        name: a.name,
        usageType: a.usageType,
        fileType: a.fileType,
        url: a.url,
        priority: a.priority,
      }));
    } catch {
      message.error('商户详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMerchantStatusOptions().then((options) => {
  statusOptions.value = options;
});

getMerchantWebOptionsApi()
  .then((groups) => {
    typeOptions.value = groups.types ?? [];
    usageOptions.value = groups.usageTypes ?? [];
  })
  .catch(() => {
    // 字典失败时用表单内兜底，不阻塞录入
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
    const params: MerchantUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      // 商户级证照附件全量覆盖：始终提交当前列表
      attachments: editForm.attachments,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.type !== undefined) params.type = editForm.type;
    if (editForm.contactName !== undefined)
      params.contactName = editForm.contactName;
    if (editForm.phone !== undefined) params.phone = editForm.phone;
    if (editForm.description !== undefined)
      params.description = editForm.description;

    await upsertMerchantApi(params);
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
      message="商户说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>商户是结算 / 资质主体，一个商户可拥有多个门店。</li>
          <li>商户编码创建后不可修改；门店经营信息与支付门店号在「门店管理」维护。</li>
          <li>营业执照、经营许可证等证照作为商户级附件挂在本页。</li>
        </ul>
      </template>
    </Alert>

    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="商户名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入商户名称" />
      </Form.Item>
      <Form.Item label="商户编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="商户类型" name="type">
        <Select
          v-model:value="editForm.type"
          allow-clear
          placeholder="请选择商户类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="联系人" name="contactName">
        <Input
          v-model:value="editForm.contactName"
          placeholder="请输入主体联系人"
        />
      </Form.Item>
      <Form.Item label="联系电话" name="phone">
        <Input v-model:value="editForm.phone" placeholder="请输入联系电话" />
      </Form.Item>
      <Form.Item label="证照附件" name="attachments">
        <MerchantAttachmentManager
          v-model="editForm.attachments"
          :usage-options="usageOptions"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          class="w-full"
          :min="0"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="商户说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :rows="2"
          placeholder="请输入商户说明"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
