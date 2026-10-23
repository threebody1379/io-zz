<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import { getMemberDetailApi, getMemberStatusOptions, upsertMemberApi } from '#/api';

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
  id?: number;
  nickname: string;
  phone: string;
  level?: number;
  points?: number;
  balance?: number;
  status?: EnableStatus;
}>({
  nickname: '',
  phone: '',
  level: 0,
  points: 0,
  balance: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  phone: [{ required: true, message: '请输入手机号', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.nickname = '';
  editForm.phone = '';
  editForm.level = 0;
  editForm.points = 0;
  editForm.balance = 0;
  editForm.status = 'ENABLE';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getMemberDetailApi(id as number);
      editForm.id = detail.id;
      editForm.nickname = detail.nickname;
      editForm.phone = detail.phone ?? '';
      editForm.level = detail.level ?? 0;
      editForm.points = detail.points ?? 0;
      editForm.balance = detail.balance ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberStatusOptions().then((options) => {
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
    return false;
  }
  saving.value = true;
  try {
    await upsertMemberApi({
      nickname: editForm.nickname,
      phone: editForm.phone,
      level: editForm.level,
      points: editForm.points,
      balance: editForm.balance,
      status: editForm.status as EnableStatus,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    });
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
      message="会员说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>手机号加密存储，列表/详情展示为明文。</li>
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
      <Form.Item label="昵称" name="nickname">
        <Input v-model:value="editForm.nickname" placeholder="请输入昵称" />
      </Form.Item>
      <Form.Item label="手机号" name="phone">
        <Input v-model:value="editForm.phone" placeholder="请输入手机号" />
      </Form.Item>
      <Form.Item label="会员等级" name="level">
        <InputNumber v-model:value="editForm.level" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="积分" name="points">
        <InputNumber v-model:value="editForm.points" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="账户余额" name="balance">
        <InputNumber v-model:value="editForm.balance" :min="0" :precision="2" class="w-full" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
