<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberInvoiceTitleDTO,
  MemberInvoiceTitleType,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Checkbox, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getMemberInvoiceTitleDetailApi,
  getMemberInvoiceTitleStatusOptions,
  getMemberInvoiceTitleTypeOptions,
  upsertMemberInvoiceTitleApi,
} from '#/api';

import MemberSelect from '../components/member-select.vue';

const props = defineProps<{
  id?: number;
  /** 会员ID（详情内嵌进入时固定会员，隐藏会员选择） */
  memberId?: number;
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
  isDefault: boolean;
  memberId?: number;
  status?: EnableStatus;
  taxNo: string;
  title: string;
  type?: MemberInvoiceTitleType;
}>({
  memberId: undefined,
  type: 'PERSONAL',
  title: '',
  taxNo: '',
  isDefault: false,
  status: 'ENABLE',
});

/** 编辑前是否为默认抬头（用于计算 enabled/disabled 增量） */
const originDefault = ref(false);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  memberId: [{ required: true, message: '请选择会员', trigger: 'change' }],
  type: [{ required: true, message: '请选择抬头类型', trigger: 'change' }],
  title: [{ required: true, message: '请输入抬头名称', trigger: 'blur' }],
  // 单位抬头必须填写纳税人识别号
  taxNo: [
    {
      validator: async (_rule, value: string) => {
        if (editForm.type === 'COMPANY' && !value) {
          throw new Error('单位抬头必须填写纳税人识别号');
        }
      },
      trigger: 'blur',
    },
  ],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 是否单位抬头 */
const isCompany = computed(() => editForm.type === 'COMPANY');

/** 默认抬头变更：按增量语义提交特性位 */
const featureDiff = computed(() => {
  if (editForm.isDefault === originDefault.value) return {};
  return editForm.isDefault
    ? { enabledFeatures: ['DEFAULT' as const] }
    : { disabledFeatures: ['DEFAULT' as const] };
});

function resetForm() {
  editForm.id = undefined;
  editForm.memberId = props.memberId;
  editForm.type = 'PERSONAL';
  editForm.title = '';
  editForm.taxNo = '';
  editForm.isDefault = false;
  editForm.status = 'ENABLE';
  originDefault.value = false;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail: MemberInvoiceTitleDTO = await getMemberInvoiceTitleDetailApi(id as number);
      editForm.id = detail.id;
      editForm.memberId = detail.memberId;
      editForm.type = detail.type ?? 'PERSONAL';
      editForm.title = detail.title ?? '';
      editForm.taxNo = detail.taxNo ?? '';
      editForm.isDefault = detail.features?.includes('DEFAULT') ?? false;
      editForm.status = detail.status ?? 'ENABLE';
      originDefault.value = editForm.isDefault;
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 抬头类型切换时重新校验纳税人识别号 */
watch(
  () => editForm.type,
  () => {
    editFormRef.value?.clearValidate(['taxNo']);
  },
);

getMemberInvoiceTitleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberInvoiceTitleStatusOptions().then((options) => {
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
    await upsertMemberInvoiceTitleApi({
      memberId: editForm.memberId as number,
      type: editForm.type as MemberInvoiceTitleType,
      title: editForm.title,
      taxNo: editForm.taxNo,
      status: editForm.status,
      ...featureDiff.value,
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
      message="发票抬头说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>每个会员可维护多个抬头，默认抬头唯一（设置默认时自动清掉该会员其它抬头的默认位）。</li>
          <li>个人抬头填名称即可；单位抬头必须填写纳税人识别号。</li>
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
      <Form.Item v-if="!props.memberId" label="会员" name="memberId">
        <MemberSelect v-model:value="editForm.memberId" />
      </Form.Item>
      <Form.Item label="抬头类型" name="type">
        <Select
          v-model:value="editForm.type"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="抬头名称" name="title">
        <Input
          v-model:value="editForm.title"
          :placeholder="isCompany ? '请输入单位名称' : '请输入个人姓名'"
        />
      </Form.Item>
      <Form.Item label="纳税人识别号" name="taxNo">
        <Input
          v-model:value="editForm.taxNo"
          :placeholder="isCompany ? '单位抬头必填' : '选填'"
        />
      </Form.Item>
      <Form.Item label="默认抬头" name="isDefault">
        <Checkbox v-model:checked="editForm.isDefault">设为默认抬头</Checkbox>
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
