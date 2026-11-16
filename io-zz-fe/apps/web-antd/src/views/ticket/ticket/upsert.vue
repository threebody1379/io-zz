<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { WebOption, WorkGroupDTO } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getTicketCategoryOptions,
  getTicketDetailApi,
  getTicketPriorityOptions,
  getTicketStatusOptions,
  getWorkGroupListApi,
  upsertTicketApi,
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
  code: string;
  id?: number;
  title: string;
  content?: string;
  category?: string;
  priority?: string;
  status?: string;
  assigneeName?: string;
  handleWorkGroupId?: number;
  contact?: string;
  phone?: string;
}>({
  code: '',
  title: '',
  content: '',
  category: undefined,
  priority: 'NORMAL',
  status: 'PENDING',
  assigneeName: '',
  handleWorkGroupId: undefined,
  contact: '',
  phone: '',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入工单编号', trigger: 'blur' }],
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  priority: [{ required: true, message: '请选择优先级', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const categoryOptions = ref<WebOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.title = '';
  editForm.content = '';
  editForm.category = undefined;
  editForm.priority = 'NORMAL';
  editForm.status = 'PENDING';
  editForm.assigneeName = '';
  editForm.handleWorkGroupId = undefined;
  editForm.contact = '';
  editForm.phone = '';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getTicketDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.title = detail.title;
      editForm.content = detail.content;
      editForm.category = detail.category;
      editForm.priority = detail.priority ?? 'NORMAL';
      editForm.status = detail.status ?? 'PENDING';
      editForm.assigneeName = detail.assigneeName;
      editForm.handleWorkGroupId = detail.handleWorkGroupId;
      editForm.contact = detail.contact;
      editForm.phone = detail.phone;
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getTicketCategoryOptions().then((options) => {
  categoryOptions.value = options;
});
getTicketPriorityOptions().then((options) => {
  priorityOptions.value = options;
});
getTicketStatusOptions().then((options) => {
  statusOptions.value = options;
});

const groupOptions = ref<WorkGroupDTO[]>([]);
getWorkGroupListApi({ status: 'ENABLE' })
  .then((list) => {
    groupOptions.value = list;
  })
  .catch(() => {
    groupOptions.value = [];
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
    // 审计字段不传，由后端从登录上下文注入
    await upsertTicketApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      title: editForm.title,
      content: editForm.content,
      category: editForm.category,
      priority: editForm.priority as string,
      status: editForm.status as string,
      assigneeName: editForm.assigneeName,
      handleWorkGroupId: editForm.handleWorkGroupId,
      handleWorkGroupName: groupOptions.value.find((g) => g.id === editForm.handleWorkGroupId)?.name,
      contact: editForm.contact,
      phone: editForm.phone,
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
      message="工单说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>工单编号创建后不可修改。</li>
          <li>未指定处理人时，默认当前登录人为处理人。</li>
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
      <Form.Item label="工单编号" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="请输入工单编号" />
      </Form.Item>
      <Form.Item label="标题" name="title">
        <Input v-model:value="editForm.title" placeholder="请输入标题" />
      </Form.Item>
      <Form.Item label="内容" name="content">
        <Input.TextArea
          v-model:value="editForm.content"
          :auto-size="{ minRows: 3, maxRows: 6 }"
          placeholder="请输入内容/描述"
        />
      </Form.Item>
      <Form.Item label="分类" name="category">
        <Select
          v-model:value="editForm.category"
          allow-clear
          placeholder="请选择分类"
          :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <Select
          v-model:value="editForm.priority"
          :options="priorityOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="处理工作组" name="handleWorkGroupId">
        <Select
          v-model:value="editForm.handleWorkGroupId"
          allow-clear
          placeholder="请选择处理工作组（可留空直接指派处理人）"
          :options="groupOptions.filter((g) => typeof g.id === 'number').map((g) => ({ label: g.name, value: g.id as number }))"
        />
      </Form.Item>
      <Form.Item label="处理人" name="assigneeName">
        <Input v-model:value="editForm.assigneeName" placeholder="请输入处理人姓名" />
      </Form.Item>
      <Form.Item label="联系人" name="contact">
        <Input v-model:value="editForm.contact" placeholder="请输入联系人" />
      </Form.Item>
      <Form.Item label="联系电话" name="phone">
        <Input v-model:value="editForm.phone" placeholder="请输入联系电话" />
      </Form.Item>
    </Form>
  </Spin>
</template>
