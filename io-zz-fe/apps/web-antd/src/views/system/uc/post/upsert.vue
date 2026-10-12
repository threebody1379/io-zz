<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WebOption } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import {
  getPostDetailApi,
  getPostStatusOptions,
  upsertPostApi,
} from '#/api';

/** 编辑时的岗位 ID，不传或为空表示新增 */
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
  code: string;
  id?: number;
  name: string;
  priority?: number;
  status?: EnableStatus;
}>({
  code: '',
  name: '',
  priority: 1,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入岗位编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 岗位状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
const statusOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.priority = 1;
  editForm.status = 'ENABLE';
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
      const detail = await getPostDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.name = detail.name;
      editForm.priority = detail.priority ?? 1;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('岗位详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getPostStatusOptions().then((options) => {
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
    // 审计字段规范：新增/编辑不传创建人/时间、修改人/时间等任何审计字段，
    // 由后端从登录上下文注入（见 #/api/common 顶部约定）
    await upsertPostApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      priority: editForm.priority,
      status: editForm.status as EnableStatus,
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
    <!-- 功能说明 -->
    <!-- 功能说明（字号下调，避免说明区抢占表单阅读重心） -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="岗位说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>
            岗位代表用户在组织中的职位（如开发工程师），本身不授予权限，权限请通过角色管理分配。
          </li>
          <li>新增岗位后，可在用户管理中为用户选择一个或多个岗位。</li>
          <li>排序优先级数字越小越靠前；岗位编码建议使用简短大写形式（如 QA）。</li>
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
      <Form.Item label="岗位编码" name="code">
        <Input v-model:value="editForm.code" placeholder="请输入岗位编码（如 QA）" />
      </Form.Item>
      <Form.Item label="岗位名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入岗位名称" />
      </Form.Item>
      <Form.Item label="排序优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数字越小越靠前"
        />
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
