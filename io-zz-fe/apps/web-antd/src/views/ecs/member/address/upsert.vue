<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberAddressDTO,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Checkbox, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getMemberAddressDetailApi,
  getMemberAddressStatusOptions,
  upsertMemberAddressApi,
} from '#/api';
import { createMobileRule } from '#/utils/validate';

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
  city: string;
  detail: string;
  district: string;
  id?: number;
  isDefault: boolean;
  memberId?: number;
  province: string;
  receiverName: string;
  receiverPhone: string;
  status?: EnableStatus;
}>({
  memberId: undefined,
  receiverName: '',
  receiverPhone: '',
  province: '',
  city: '',
  district: '',
  detail: '',
  isDefault: false,
  status: 'ENABLE',
});

/** 编辑前是否为默认地址（用于计算 enabled/disabled 增量） */
const originDefault = ref(false);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  memberId: [{ required: true, message: '请选择会员', trigger: 'change' }],
  receiverName: [{ required: true, message: '请输入收货人', trigger: 'blur' }],
  receiverPhone: [
    { required: true, message: '请输入收货电话', trigger: 'blur' },
    createMobileRule(),
  ],
  province: [{ required: true, message: '请输入省份', trigger: 'blur' }],
  city: [{ required: true, message: '请输入城市', trigger: 'blur' }],
  detail: [{ required: true, message: '请输入详细地址', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

/** 默认地址变更：按增量语义提交特性位 */
const featureDiff = computed(() => {
  if (editForm.isDefault === originDefault.value) return {};
  return editForm.isDefault ? { enabledFeatures: ['DEFAULT' as const] } : { disabledFeatures: ['DEFAULT' as const] };
});

function resetForm() {
  editForm.id = undefined;
  editForm.memberId = props.memberId;
  editForm.receiverName = '';
  editForm.receiverPhone = '';
  editForm.province = '';
  editForm.city = '';
  editForm.district = '';
  editForm.detail = '';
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
      const detail: MemberAddressDTO = await getMemberAddressDetailApi(id as number);
      editForm.id = detail.id;
      editForm.memberId = detail.memberId;
      editForm.receiverName = detail.receiverName ?? '';
      editForm.receiverPhone = detail.receiverPhone ?? '';
      editForm.province = detail.province ?? '';
      editForm.city = detail.city ?? '';
      editForm.district = detail.district ?? '';
      editForm.detail = detail.detail ?? '';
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

getMemberAddressStatusOptions().then((options) => {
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
    await upsertMemberAddressApi({
      memberId: editForm.memberId as number,
      receiverName: editForm.receiverName,
      receiverPhone: editForm.receiverPhone,
      province: editForm.province,
      city: editForm.city,
      district: editForm.district,
      detail: editForm.detail,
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
      message="地址说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>每个会员可维护多个地址，默认地址唯一（设置默认时自动清掉该会员其它地址的默认位）。</li>
          <li>收货电话加密存储，列表/详情展示为明文。</li>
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
      <Form.Item label="收货人" name="receiverName">
        <Input v-model:value="editForm.receiverName" placeholder="请输入收货人" />
      </Form.Item>
      <Form.Item label="收货电话" name="receiverPhone">
        <Input v-model:value="editForm.receiverPhone" placeholder="请输入收货电话" />
      </Form.Item>
      <Form.Item label="省份" name="province">
        <Input v-model:value="editForm.province" placeholder="请输入省份" />
      </Form.Item>
      <Form.Item label="城市" name="city">
        <Input v-model:value="editForm.city" placeholder="请输入城市" />
      </Form.Item>
      <Form.Item label="区/县" name="district">
        <Input v-model:value="editForm.district" placeholder="选填" />
      </Form.Item>
      <Form.Item label="详细地址" name="detail">
        <Input v-model:value="editForm.detail" placeholder="请输入详细地址" />
      </Form.Item>
      <Form.Item label="默认地址" name="isDefault">
        <Checkbox v-model:checked="editForm.isDefault">设为默认地址</Checkbox>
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
