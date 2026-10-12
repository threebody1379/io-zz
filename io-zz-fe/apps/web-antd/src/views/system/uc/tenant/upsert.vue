<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { TenantType, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import dayjs from 'dayjs';

import { DatePicker, Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getTenantDetailApi, getTenantTypeOptions, upsertTenantApi } from '#/api';
import { DATE_TIME_FORMAT, DATE_TIME_FORMAT_ISO } from '#/utils/time';

/** 编辑时的租户 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  address?: string;
  code?: string;
  contact?: string;
  email?: string;
  expireTime?: dayjs.Dayjs | null;
  id?: number;
  name: string;
  type?: TenantType;
  websites?: string[];
}>({
  code: undefined,
  name: '',
  type: undefined,
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入租户编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入租户名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择租户类型', trigger: 'change' }],
};

/** 租户类型下拉选项（web-options 缓存，含内置兜底） */
const typeOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = undefined;
  editForm.name = '';
  editForm.type = undefined;
  editForm.contact = undefined;
  editForm.email = undefined;
  editForm.address = undefined;
  editForm.websites = undefined;
  editForm.expireTime = null;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 新增模式无需回填
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getTenantDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.name = detail.name;
      editForm.type = detail.type;
      editForm.contact = detail.contact;
      editForm.email = detail.email;
      editForm.address = detail.address;
      editForm.websites = detail.websites?.length ? [...detail.websites] : undefined;
      editForm.expireTime = detail.expireTime ? dayjs(detail.expireTime) : null;
    } catch {
      message.error('租户详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getTenantTypeOptions().then((options) => {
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
    // 审计字段规范：新增/编辑不传创建人/时间、修改人/时间等任何审计字段，
    // 由后端从登录上下文注入（见 #/api/common 顶部约定）
    await upsertTenantApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      type: editForm.type as TenantType,
      // 空字符串会触发后端参数校验失败，仅传有值字段
      ...(editForm.contact?.trim() ? { contact: editForm.contact.trim() } : {}),
      ...(editForm.email?.trim() ? { email: editForm.email.trim() } : {}),
      ...(editForm.address?.trim() ? { address: editForm.address.trim() } : {}),
      ...(editForm.websites?.length
        ? {
            websites: editForm.websites
              .map((item) => item.trim())
              .filter(Boolean),
          }
        : {}),
      ...(editForm.expireTime
        ? { expireTime: editForm.expireTime.format(DATE_TIME_FORMAT_ISO) }
        : {}),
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
    <Form
      ref="editFormRef"
      :label-col="{ span: 8 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 16 }"
    >
      <Form.Item label="租户编码" name="code">
        <!-- 编码为租户唯一标识，编辑模式不允许修改 -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="请输入租户编码（如 ACME）"
        />
      </Form.Item>
      <Form.Item label="租户名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入租户名称" />
      </Form.Item>
      <Form.Item label="租户类型" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择租户类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="联系人" name="contact">
        <Input v-model:value="editForm.contact" placeholder="请输入联系人" />
      </Form.Item>
      <Form.Item label="邮箱" name="email">
        <Input v-model:value="editForm.email" placeholder="请输入联系邮箱" />
      </Form.Item>
      <Form.Item label="地址" name="address">
        <Input v-model:value="editForm.address" placeholder="请输入地址" />
      </Form.Item>
      <Form.Item label="网站" name="websites">
        <Select
          v-model:value="editForm.websites"
          mode="tags"
          placeholder="输入后回车添加，可添加多个"
          :token-separators="[',', '，']"
        />
      </Form.Item>
      <Form.Item label="过期时间" name="expireTime">
        <DatePicker
          v-model:value="editForm.expireTime"
          class="w-full"
          :format="DATE_TIME_FORMAT"
          placeholder="留空表示长期有效"
          show-time
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
