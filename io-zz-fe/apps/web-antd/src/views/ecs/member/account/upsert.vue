<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberAccountDTO,
  MemberAccountType,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getMemberAccountDetailApi,
  getMemberAccountStatusOptions,
  getMemberAccountTypeOptions,
  upsertMemberAccountApi,
} from '#/api';

import MemberSelect from '../components/member-select.vue';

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
  memberId?: number;
  name: string;
  status?: EnableStatus;
  type?: MemberAccountType;
}>({
  memberId: undefined,
  type: undefined,
  name: '',
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  memberId: [{ required: true, message: '请选择会员', trigger: 'change' }],
  type: [{ required: true, message: '请选择账户类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.memberId = undefined;
  editForm.type = undefined;
  editForm.name = '';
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
      const detail: MemberAccountDTO = await getMemberAccountDetailApi(id as number);
      editForm.id = detail.id;
      editForm.memberId = detail.memberId;
      editForm.type = detail.type;
      editForm.name = detail.name ?? '';
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberAccountTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberAccountStatusOptions().then((options) => {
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
    await upsertMemberAccountApi({
      memberId: editForm.memberId as number,
      type: editForm.type as MemberAccountType,
      name: editForm.name,
      status: editForm.status,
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
      message="账户说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>每个会员拥有积分账户与余额账户两个账户，新建会员时自动初始化。</li>
          <li>金额只能通过「交易」变更，本表单不允许直接修改金额。</li>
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
      <Form.Item label="会员" name="memberId">
        <MemberSelect v-model:value="editForm.memberId" />
      </Form.Item>
      <Form.Item label="账户类型" name="type">
        <Select
          v-model:value="editForm.type"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择账户类型"
        />
      </Form.Item>
      <Form.Item label="账户名称" name="name">
        <Input v-model:value="editForm.name" placeholder="选填，如 积分账户" />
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
