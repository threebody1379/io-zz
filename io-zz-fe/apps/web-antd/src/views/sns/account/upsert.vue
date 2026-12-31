<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  SnsAccountPlatform,
  SnsAccountType,
  SnsAccountTypeOption,
  SnsAccountUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import ImageUploader from '#/components/uploader/ImageUploader.vue';

import {
  ENABLE_STATUS_OPTIONS,
  getSnsAccountDetailApi,
  getSnsAccountPlatformOptions,
  getSnsAccountStatusOptions,
  getSnsAccountTypeOptions,
  getSnsAccountTypesByPlatform,
  resolveSnsAccountConfigFields,
  SNS_ACCOUNT_PLATFORM_OPTIONS,
  upsertSnsAccountApi,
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
const editForm = reactive<{
  accountType?: SnsAccountType;
  appId: string;
  appSecret: string;
  avatarUrl: string;
  id?: number;
  nickname: string;
  platform?: SnsAccountPlatform;
  platformAccountId: string;
  remark: string;
  status?: EnableStatus;
}>({
  platform: undefined,
  accountType: undefined,
  platformAccountId: '',
  appId: '',
  appSecret: '',
  nickname: '',
  avatarUrl: '',
  status: 'ENABLE',
  remark: '',
});

/** 平台配置字段值（按字段元数据动态渲染） */
const configForm = reactive<Record<string, string>>({});

const platformOptions = ref<WebOption[]>(SNS_ACCOUNT_PLATFORM_OPTIONS);
const statusOptions = ref<WebOption[]>(ENABLE_STATUS_OPTIONS);
const typeOptions = ref<SnsAccountTypeOption[]>([]);

const availableTypeOptions = computed(() =>
  getSnsAccountTypesByPlatform(editForm.platform, typeOptions.value),
);

const configFields = computed(() =>
  resolveSnsAccountConfigFields(editForm.accountType, typeOptions.value),
);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  platform: [{ required: true, message: '请选择平台', trigger: 'change' }],
  accountType: [{ required: true, message: '请选择账号类型', trigger: 'change' }],
  platformAccountId: [{ required: true, message: '请输入平台账号ID', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 编辑时 appSecret 可留空表示沿用原凭证 */
const rules = computed<Record<string, RuleObject | RuleObject[]>>(() =>
  isEdit.value
    ? editRules
    : {
        ...editRules,
        appSecret: [{ required: true, message: '请输入应用密钥', trigger: 'blur' }],
      },
);

/** 按当前类型重建配置表单，尽量保留已填值 */
function syncConfigForm() {
  const next: Record<string, string> = {};
  configFields.value.forEach((field) => {
    next[field.name] = configForm[field.name] ?? '';
  });
  Object.keys(configForm).forEach((key) => {
    delete configForm[key];
  });
  Object.assign(configForm, next);
}

function resetForm() {
  editForm.id = undefined;
  editForm.platform = undefined;
  editForm.accountType = undefined;
  editForm.platformAccountId = '';
  editForm.appId = '';
  editForm.appSecret = '';
  editForm.nickname = '';
  editForm.avatarUrl = '';
  editForm.status = 'ENABLE';
  editForm.remark = '';
  syncConfigForm();
}

function handlePlatformChange() {
  if (
    editForm.accountType
    && !availableTypeOptions.value.some((item) => item.code === editForm.accountType)
  ) {
    editForm.accountType = undefined;
  }
  syncConfigForm();
}

function handleTypeChange() {
  syncConfigForm();
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    loading.value = true;
    try {
      const [platforms, statuses, types, detail] = await Promise.all([
        getSnsAccountPlatformOptions().catch(() => SNS_ACCOUNT_PLATFORM_OPTIONS),
        getSnsAccountStatusOptions().catch(() => ENABLE_STATUS_OPTIONS),
        getSnsAccountTypeOptions().catch(() => []),
        isEdit.value
          ? getSnsAccountDetailApi(id as number).catch(() => {
              message.error('账号详情加载失败');
              return null;
            })
          : Promise.resolve(null),
      ]);
      platformOptions.value = platforms;
      statusOptions.value = statuses;
      typeOptions.value = types;
      if (!detail) {
        return;
      }
      editForm.id = detail.id;
      editForm.platform = detail.platform;
      editForm.accountType = detail.accountType;
      editForm.platformAccountId = detail.platformAccountId ?? '';
      editForm.appId = detail.appId ?? '';
      // 打码值不回填，留空表示不修改
      editForm.appSecret = '';
      editForm.nickname = detail.nickname ?? '';
      editForm.avatarUrl = detail.avatarUrl ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.remark = detail.remark ?? '';
      configFields.value.forEach((field) => {
        const value = detail.config?.[field.name];
        configForm[field.name] = value === undefined || value === null ? '' : String(value);
      });
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

watch(configFields, syncConfigForm);

/** 提交新增/修改（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const config: Record<string, string> = {};
    configFields.value.forEach((field) => {
      config[field.name] = configForm[field.name] ?? '';
    });
    const params: SnsAccountUpsertParams = {
      platform: editForm.platform as SnsAccountPlatform,
      accountType: editForm.accountType as SnsAccountType,
      platformAccountId: editForm.platformAccountId.trim(),
      appId: editForm.appId.trim(),
      // 编辑留空表示沿用原密钥；审计字段不传
      ...(editForm.appSecret.trim() ? { appSecret: editForm.appSecret.trim() } : {}),
      nickname: editForm.nickname.trim(),
      avatarUrl: editForm.avatarUrl.trim(),
      status: editForm.status as EnableStatus,
      config,
      remark: editForm.remark.trim(),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertSnsAccountApi(params);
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
      message="SNS 账号说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>平台、账号类型、平台账号 ID 构成账号身份，创建后不可修改。</li>
          <li>应用密钥加密存储、仅打码展示；编辑时留空表示沿用原密钥。</li>
          <li>平台配置只放非敏感参数，令牌 / Cookie 由系统在独立令牌表维护。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="平台" name="platform">
        <Select
          v-model:value="editForm.platform"
          :disabled="isEdit"
          :options="platformOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择平台"
          @change="handlePlatformChange"
        />
      </Form.Item>
      <Form.Item label="账号类型" name="accountType">
        <Select
          v-model:value="editForm.accountType"
          :disabled="isEdit"
          :options="availableTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择账号类型"
          @change="handleTypeChange"
        />
      </Form.Item>
      <Form.Item label="平台账号ID" name="platformAccountId">
        <Input v-model:value="editForm.platformAccountId" :disabled="isEdit" placeholder="请输入平台账号ID" />
      </Form.Item>
      <Form.Item label="AppID" name="appId">
        <Input v-model:value="editForm.appId" placeholder="请输入开发信息 AppID" />
      </Form.Item>
      <Form.Item label="AppSecret" name="appSecret">
        <Input.Password
          v-model:value="editForm.appSecret"
          placeholder="新增必填；编辑留空表示不修改"
        />
      </Form.Item>
      <Form.Item label="账号昵称" name="nickname">
        <Input v-model:value="editForm.nickname" placeholder="请输入账号昵称" />
      </Form.Item>
      <Form.Item label="头像" name="avatarUrl">
        <ImageUploader
          v-model="editForm.avatarUrl"
          biz-type="sns-account-avatar"
          tip="上传图片后自动裁剪为 1:1，保存时提交头像地址"
          upload-text="上传头像"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="editForm.remark" placeholder="请输入备注" />
      </Form.Item>
      <Form.Item v-for="field in configFields" :key="field.name" :label="field.meta.label">
        <Input
          v-model:value="configForm[field.name]"
          :placeholder="field.meta.placeholder"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
