<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  TemplateDTO,
  TicketCategoryOption,
  TicketTypeUpsertParams,
  WebOption,
  WorkGroupDTO,
} from '#/api';

import { onMounted, reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getTemplateListApi,
  getTicketCategoryOptions,
  getTicketPriorityOptions,
  getTicketTypeDetailApi,
  getWorkGroupListApi,
  upsertTicketTypeApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

const DISPATCH_OPTIONS: WebOption[] = [
  { code: 'MANUAL', name: '人工认领' },
  { code: 'LEAST_LOAD', name: '自动分配（最少工单优先）' },
];

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<TicketTypeUpsertParams>({
  id: undefined,
  code: '',
  name: '',
  description: undefined,
  categoryId: undefined,
  flowTemplateCode: undefined,
  defaultPriority: 'NORMAL',
  defaultWorkGroupId: undefined,
  defaultWorkGroupName: undefined,
  defaultDispatchStrategy: 'MANUAL',
  sort: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入类型编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入类型名称', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择工单分类', trigger: 'change' }],
};

const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);
const workGroupOptions = ref<WorkGroupDTO[]>([]);
const templateOptions = ref<TemplateDTO[]>([]);

function resetForm() {
  Object.assign(editForm, {
    id: undefined,
    code: '',
    name: '',
    description: undefined,
    categoryId: undefined,
    flowTemplateCode: undefined,
    defaultPriority: 'NORMAL',
    defaultWorkGroupId: undefined,
    defaultWorkGroupName: undefined,
    defaultDispatchStrategy: 'MANUAL',
    sort: 0,
    status: 'ENABLE' as EnableStatus,
  });
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getTicketTypeDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.name = detail.name;
      editForm.description = detail.description;
      editForm.categoryId = detail.categoryId;
      editForm.flowTemplateCode = detail.flowTemplateCode;
      editForm.defaultPriority = detail.defaultPriority;
      editForm.defaultWorkGroupId = detail.defaultWorkGroupId;
      editForm.defaultWorkGroupName = detail.defaultWorkGroupName;
      editForm.defaultDispatchStrategy = detail.defaultDispatchStrategy;
      editForm.sort = detail.sort ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('工单类型详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(async () => {
  const [categories, priorities, groups, templates] = await Promise.allSettled([
    getTicketCategoryOptions(),
    getTicketPriorityOptions(),
    getWorkGroupListApi({ status: 'ENABLE' }),
    getTemplateListApi({ status: 'ENABLED', limitSize: 200 }),
  ]);
  if (categories.status === 'fulfilled') categoryOptions.value = categories.value;
  if (priorities.status === 'fulfilled') priorityOptions.value = priorities.value;
  if (groups.status === 'fulfilled') workGroupOptions.value = groups.value;
  if (templates.status === 'fulfilled') {
    templateOptions.value = templates.value.filter((item) => !!item.flowableDefId);
  }
});

function onWorkGroupChange(value: unknown) {
  const id = typeof value === 'number' ? value : undefined;
  editForm.defaultWorkGroupName = workGroupOptions.value.find((g) => g.id === id)?.name;
}

/** 提交新增/修改，由抽屉底栏按钮调用 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: TicketTypeUpsertParams = {
      code: editForm.code?.trim(),
      name: editForm.name?.trim(),
      description: editForm.description || undefined,
      categoryId: editForm.categoryId,
      flowTemplateCode: editForm.flowTemplateCode || undefined,
      defaultPriority: editForm.defaultPriority,
      defaultWorkGroupId: editForm.defaultWorkGroupId,
      defaultWorkGroupName: editForm.defaultWorkGroupName,
      defaultDispatchStrategy: editForm.defaultDispatchStrategy,
      sort: editForm.sort ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) params.id = editForm.id;
    await upsertTicketTypeApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="类型编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="如 FAULT_NETWORK"
        />
        <template v-if="isEdit">
          <div class="mt-1 text-xs text-muted-foreground">创建后不可修改</div>
        </template>
      </Form.Item>
      <Form.Item label="类型名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 网络故障" />
      </Form.Item>
      <Form.Item label="归属分类" name="categoryId">
        <Select
          v-model:value="editForm.categoryId"
          placeholder="请选择工单分类"
          :options="categoryOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="流程模板" name="flowTemplateCode">
        <Select
          v-model:value="editForm.flowTemplateCode"
          allow-clear
          placeholder="选择已发布的流程模板（可选）"
          :options="templateOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="默认优先级" name="defaultPriority">
        <Select
          v-model:value="editForm.defaultPriority"
          :options="priorityOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="默认工作组" name="defaultWorkGroupId">
        <Select
          v-model:value="editForm.defaultWorkGroupId"
          allow-clear
          :options="workGroupOptions.map((item) => ({ label: item.name, value: item.id as number }))"
          @change="onWorkGroupChange"
        />
      </Form.Item>
      <Form.Item label="默认分配策略" name="defaultDispatchStrategy">
        <Select
          v-model:value="editForm.defaultDispatchStrategy"
          :options="DISPATCH_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="排序" name="sort">
        <InputNumber v-model:value="editForm.sort" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="STATUS_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="类型说明" name="description">
        <Input.TextArea v-model:value="editForm.description" :rows="3" />
      </Form.Item>
    </Form>
  </Spin>
</template>
