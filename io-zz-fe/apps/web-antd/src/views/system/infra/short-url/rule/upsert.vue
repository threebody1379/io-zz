<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { ShortUrlRuleStatus, ShortUrlRuleUpsertParams, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Spin,
} from 'ant-design-vue';

import {
  getShortUrlRuleDetailApi,
  getShortUrlRuleStatusOptions,
  upsertShortUrlRuleApi,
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
  code?: string;
  expireSec?: number;
  maxAccessLimit?: number;
  name?: string;
  originalHost?: string;
  shortCodeHost?: string;
  status?: ShortUrlRuleStatus;
}>({
  name: '',
  code: '',
  originalHost: '',
  shortCodeHost: '',
  expireSec: undefined,
  maxAccessLimit: undefined,
  status: undefined,
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入规则编码', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.originalHost = '';
  editForm.shortCodeHost = '';
  editForm.expireSec = undefined;
  editForm.maxAccessLimit = undefined;
  editForm.status = undefined;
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
      const detail = await getShortUrlRuleDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.originalHost = detail.originalHost ?? '';
      editForm.shortCodeHost = detail.shortCodeHost ?? '';
      editForm.expireSec = detail.expireSec;
      editForm.maxAccessLimit = detail.maxAccessLimit;
      editForm.status = detail.status;
    } catch {
      message.error('规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getShortUrlRuleStatusOptions().then((options) => {
  statusOptions.value = options;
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
    const params: ShortUrlRuleUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      originalHost: trimText(editForm.originalHost),
      shortCodeHost: trimText(editForm.shortCodeHost),
      // 0 / 空 / 负值统一视为不限制，不提交给后端
      expireSec:
        editForm.expireSec !== undefined && editForm.expireSec > 0
          ? editForm.expireSec
          : undefined,
      maxAccessLimit:
        editForm.maxAccessLimit !== undefined && editForm.maxAccessLimit > 0
          ? editForm.maxAccessLimit
          : undefined,
      status: editForm.status as ShortUrlRuleStatus,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertShortUrlRuleApi(params);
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
      message="短链规则说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>规则编码（code）唯一，短链通过 ruleCode 引用此规则；创建后编码不可变更。</li>
          <li>原始主机域名用于拼接原始路径，短码主机域名为短链对外访问域名。</li>
          <li>过期时长与最大访问次数留空或填 0 表示不限制（长期有效）。</li>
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
      <Form.Item label="规则名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 系统通知短链" />
      </Form.Item>
      <Form.Item
        label="规则编码"
        name="code"
        :extra="isEdit ? '编码唯一且不可修改' : undefined"
      >
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="唯一编码，如 system-notify"
        />
      </Form.Item>
      <Form.Item label="原始主机域名" name="originalHost">
        <Input v-model:value="editForm.originalHost" placeholder="如 https://example.com" />
      </Form.Item>
      <Form.Item label="短码主机域名" name="shortCodeHost">
        <Input v-model:value="editForm.shortCodeHost" placeholder="如 https://s.example.com" />
      </Form.Item>
      <Form.Item label="过期时长" name="expireSec">
        <InputNumber
          v-model:value="editForm.expireSec"
          :min="0"
          class="w-full"
          placeholder="单位秒，留空表示长期有效"
        />
        <template #extra>短链超过该时长后自动失效；0 或不填视为长期有效</template>
      </Form.Item>
      <Form.Item label="最大访问次数" name="maxAccessLimit">
        <InputNumber
          v-model:value="editForm.maxAccessLimit"
          :min="0"
          class="w-full"
          placeholder="留空表示不限制"
        />
        <template #extra>访问次数超过该上限后短链失效；0 或不填表示不限制</template>
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
