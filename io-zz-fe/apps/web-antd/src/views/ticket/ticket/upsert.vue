<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  TicketAutoAssignStrategy,
  TicketCategoryOption,
  TicketTypeDTO,
  WebOption,
  WorkGroupDTO,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  autoAssignTicketApi,
  getTicketCategoryOptions,
  getTicketDetailApi,
  getTicketPriorityOptions,
  getTicketStatusOptions,
  getTicketTypeListApi,
  getAccountListApi,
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
  bizType?: string;
  bizNo?: string;
  typeId?: number;
  categoryId?: number;
  priority?: string;
  status?: string;
  assigneePersonId?: number;
  assigneePersonName?: string;
  dispatchMode: 'AUTO' | 'MANUAL';
  handleWorkGroupId?: number;
  contact?: string;
  phone?: string;
}>({
  code: '',
  title: '',
  content: '',
  bizType: '',
  bizNo: '',
  typeId: undefined,
  categoryId: undefined,
  priority: 'NORMAL',
  status: 'PENDING',
  assigneePersonId: undefined,
  assigneePersonName: '',
  dispatchMode: 'MANUAL',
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

const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<TicketTypeDTO[]>([]);
const userOptions = ref<{ label: string; value: number }[]>([]);

/** 审批中/终态工单不允许在编辑表单里变更状态 */
const statusEditable = computed(
  () => !isEdit.value || ['PENDING', 'PROCESSING'].includes(editForm.status ?? ''),
);
const formStatusOptions = computed(() =>
  statusEditable.value
    ? statusOptions.value.filter((item) => ['PENDING', 'PROCESSING'].includes(item.code))
    : statusOptions.value.filter((item) => item.code === editForm.status),
);

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.title = '';
  editForm.content = '';
  editForm.bizType = '';
  editForm.bizNo = '';
  editForm.typeId = undefined;
  editForm.categoryId = undefined;
  editForm.priority = 'NORMAL';
  editForm.status = 'PENDING';
  editForm.assigneePersonId = undefined;
  editForm.assigneePersonName = '';
  editForm.dispatchMode = 'MANUAL';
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
      editForm.bizType = detail.bizType;
      editForm.bizNo = detail.bizNo;
      editForm.typeId = detail.typeId;
      editForm.categoryId = detail.categoryId;
      editForm.priority = detail.priority ?? 'NORMAL';
      editForm.status = detail.status ?? 'PENDING';
      editForm.assigneePersonId = detail.assigneePersonId;
      editForm.assigneePersonName = detail.assigneePersonName;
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
getAccountListApi({ status: 'ENABLE' })
  .then((users) => {
    userOptions.value = users.map((user) => ({
      label: user.nickName || user.accountName,
      value: user.id,
    }));
  })
  .catch(() => {
    userOptions.value = [];
  });

const groupOptions = ref<WorkGroupDTO[]>([]);
getWorkGroupListApi({ status: 'ENABLE' })
  .then((list) => {
    groupOptions.value = list;
  })
  .catch(() => {
    groupOptions.value = [];
  });
getTicketTypeListApi({ status: 'ENABLE', limitSize: 200 })
  .then((list) => {
    typeOptions.value = list;
  })
  .catch(() => {
    typeOptions.value = [];
  });

function onTicketTypeChange(value: unknown) {
  const typeId = typeof value === 'number' ? value : undefined;
  const type = typeOptions.value.find((item) => item.id === typeId);
  if (!type) return;
  editForm.categoryId = type.categoryId;
  editForm.priority = type.defaultPriority ?? 'NORMAL';
  if (type.defaultWorkGroupId) {
    editForm.handleWorkGroupId = type.defaultWorkGroupId;
  }
  editForm.dispatchMode = type.defaultDispatchStrategy === 'LEAST_LOAD' ? 'AUTO' : 'MANUAL';
}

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
    const handleWorkGroupName = groupOptions.value.find(
      (g) => g.id === editForm.handleWorkGroupId,
    )?.name;
    const assigneePersonName =
      userOptions.value.find((user) => user.value === editForm.assigneePersonId)?.label ??
      editForm.assigneePersonName;
    // 审计字段不传，由后端从登录上下文注入
    const saved = await upsertTicketApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      title: editForm.title,
      content: editForm.content,
      bizType: editForm.bizType,
      bizNo: editForm.bizNo,
      typeId: editForm.typeId,
      categoryId: editForm.categoryId,
      priority: editForm.priority as string,
      status: editForm.status as string,
      assigneePersonId: editForm.assigneePersonId,
      assigneePersonName,
      handleWorkGroupId: editForm.handleWorkGroupId,
      handleWorkGroupName,
      contact: editForm.contact,
      phone: editForm.phone,
    });
    const typeDefaultAuto =
      typeOptions.value.find((item) => item.id === editForm.typeId)?.defaultDispatchStrategy ===
      'LEAST_LOAD';
    const shouldAutoAssign =
      !isEdit.value &&
      !!editForm.handleWorkGroupId &&
      editForm.dispatchMode === 'AUTO' &&
      !typeDefaultAuto;
    if (saved.autoAssignFailed) {
      message.warning(
        `工单已创建，但自动分配失败：${saved.autoAssignMessage || '请手动认领或自动分配'}`,
      );
    } else if (shouldAutoAssign) {
      const ticketId = saved.ticket.id;
      if (!ticketId) {
        message.warning('工单已创建，但未返回ID，请手动认领或自动分配');
      } else {
        try {
          const strategy: TicketAutoAssignStrategy = 'LEAST_LOAD';
          await autoAssignTicketApi(ticketId, {
            handleWorkGroupId: editForm.handleWorkGroupId,
            handleWorkGroupName,
            strategy,
          });
          message.success('新增并自动分配成功');
        } catch {
          message.warning('工单已创建，但自动分配失败，请手动认领或自动分配');
        }
      }
    } else {
      message.success(isEdit.value ? '修改成功' : '新增成功');
    }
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
          <li>选择工单类型后，自动带出分类、优先级、工作组和分配策略。</li>
          <li>未指定处理人且未选择工作组时，默认当前登录人为处理人。</li>
          <li>选择工作组后，可由组内成员认领，或按“最少工单优先”自动分配。</li>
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
      <Form.Item label="业务类型" name="bizType">
        <Input v-model:value="editForm.bizType" placeholder="发起方业务类型代码，如 ORDER" />
      </Form.Item>
      <Form.Item label="业务单号" name="bizNo">
        <Input v-model:value="editForm.bizNo" placeholder="发起方业务单号，如订单号" />
      </Form.Item>
      <Form.Item label="工单类型" name="typeId">
        <Select
          v-model:value="editForm.typeId"
          allow-clear
          placeholder="选择类型后自动带出分类/优先级/工作组"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.id as number }))"
          @change="onTicketTypeChange"
        />
      </Form.Item>
      <Form.Item label="分类" name="categoryId">
        <Select
          v-model:value="editForm.categoryId"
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
          :disabled="!statusEditable"
          :options="formStatusOptions.map((item) => ({ label: item.name, value: item.code }))"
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
      <Form.Item v-if="editForm.handleWorkGroupId && !isEdit" label="分配方式">
        <Select
          v-model:value="editForm.dispatchMode"
          :options="[
            { label: '人工认领（组内成员自行认领）', value: 'MANUAL' },
            { label: '自动分配（最少工单优先）', value: 'AUTO' },
          ]"
        />
      </Form.Item>
      <Form.Item label="处理人" name="assigneePersonId">
        <Select
          v-model:value="editForm.assigneePersonId"
          allow-clear
          placeholder="请选择处理人（可留空由工作组认领）"
          :options="userOptions"
        />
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
