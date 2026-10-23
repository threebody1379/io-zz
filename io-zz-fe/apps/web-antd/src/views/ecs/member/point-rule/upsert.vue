<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberPointRuleConfigField,
  MemberPointRuleDirection,
  MemberPointRuleDTO,
  MemberPointRuleType,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin, Textarea } from 'ant-design-vue';

import {
  getMemberPointRuleDetailApi,
  getMemberPointRuleDirectionOptions,
  getMemberPointRuleStatusOptions,
  getMemberPointRuleTypeOptions,
  upsertMemberPointRuleApi,
} from '#/api';

import {
  POINT_RULE_CONFIG_FIELD_LABELS,
  POINT_RULE_REQUIRED_CONFIG_FIELDS,
} from './config-fields';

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
  /** 规则配置（键为配置字段名，随 type 动态变化） */
  config: Record<string, number | undefined>;
  description: string;
  id?: number;
  name: string;
  status?: EnableStatus;
  type?: MemberPointRuleType;
}>({
  name: '',
  type: undefined,
  description: '',
  config: {},
  status: 'ENABLE',
});

const typeOptions = ref<WebOption[]>([]);
const directionOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 当前类型对应的配置字段元数据（web-options types[].ext.fields） */
const configFields = computed<MemberPointRuleConfigField[]>(() => {
  const type = typeOptions.value.find((item) => item.code === editForm.type);
  const fields = type?.ext?.fields;
  return Array.isArray(fields) ? (fields as MemberPointRuleConfigField[]) : [];
});

/** 当前类型固定的积分方向（与 type 一一对应，无需手选） */
const directionText = computed(() => {
  const type = typeOptions.value.find((item) => item.code === editForm.type);
  const direction = type?.ext?.direction as MemberPointRuleDirection | undefined;
  return (
    directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-'
  );
});

function configFieldLabel(field: MemberPointRuleConfigField) {
  return (
    POINT_RULE_CONFIG_FIELD_LABELS[`${editForm.type}.${field.name}`] ??
    `${field.name}（${field.type}）`
  );
}

/**
 * 配置字段校验规则：必填字段 + 数值下限（按字段名索引）。
 * @description 嵌套字段的 Form.Item name 必须用数组路径（antd-vue 的 getNamePath 只做
 * toArray、不拆点号，'config.x' 会按 model['config.x'] 取值恒为 undefined），
 * 因此配置项规则随 Form.Item 的 rules 逐项传入，不走 Form 级 rules 的扁平键。
 */
const configRules = computed<Record<string, RuleObject[]>>(() => {
  const rules: Record<string, RuleObject[]> = {};
  const requiredFields =
    POINT_RULE_REQUIRED_CONFIG_FIELDS[editForm.type as MemberPointRuleType] ?? [];
  configFields.value.forEach((field) => {
    const isRequired = requiredFields.includes(field.name);
    const isDecimal = field.type === 'BigDecimal';
    // 必填字段：金额最小 0.01、积分最小 1；可选字段允许 0（如不限制）
    let min = 0;
    if (isRequired) {
      min = isDecimal ? 0.01 : 1;
    }
    const fieldRules: RuleObject[] = [];
    if (isRequired) {
      fieldRules.push({
        required: true,
        message: `请输入${configFieldLabel(field)}`,
        trigger: 'blur',
      });
    }
    fieldRules.push({ type: 'number', min, message: '数值必须大于等于 0', trigger: 'blur' });
    rules[field.name] = fieldRules;
  });
  return rules;
});

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  name: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择规则类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
}));

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.type = undefined;
  editForm.description = '';
  editForm.config = {};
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
      const detail: MemberPointRuleDTO = await getMemberPointRuleDetailApi(id as number);
      editForm.id = detail.id;
      // 规则编码由后端自动生成，编辑时不可见、不可改
      editForm.name = detail.name ?? '';
      editForm.type = detail.type;
      editForm.description = detail.description ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      const config: Record<string, number | undefined> = {};
      Object.entries(detail.config ?? {}).forEach(([key, value]) => {
        config[key] = typeof value === 'number' ? value : undefined;
      });
      editForm.config = config;
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 规则类型切换：配置结构随类型变化，重置配置表单。
 * @description 必须同步执行（flush: 'sync'）。详情回填是先赋 type 再赋 config，
 * 若按默认的 pre 时机，回调会在回填后触发并清空刚载入的 config。
 */
watch(
  () => editForm.type,
  () => {
    editForm.config = {};
  },
  { flush: 'sync' },
);

getMemberPointRuleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberPointRuleDirectionOptions().then((options) => {
  directionOptions.value = options;
});
getMemberPointRuleStatusOptions().then((options) => {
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
  // 组装 config：按当前类型的字段全量提交，未填的可选项传 null
  const config: Record<string, unknown> = {};
  configFields.value.forEach((field) => {
    config[field.name] = editForm.config[field.name] ?? null;
  });
  saving.value = true;
  try {
    await upsertMemberPointRuleApi({
      name: editForm.name,
      type: editForm.type as MemberPointRuleType,
      description: editForm.description,
      config,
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
      message="积分规则说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>规则参数随类型而异，选择类型后按提示填写配置即可。</li>
          <li>积分方向由规则类型决定：消费/签到为获得，抵扣为消耗。</li>
          <li>规则编码由后端自动生成，不可修改。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="规则名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入规则名称" />
      </Form.Item>
      <Form.Item label="规则类型" name="type">
        <Select
          v-model:value="editForm.type"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择规则类型"
        />
      </Form.Item>
      <Form.Item label="积分方向">
        <Input :value="directionText" disabled />
      </Form.Item>
      <Form.Item
        v-for="field in configFields"
        :key="field.name"
        :label="configFieldLabel(field)"
        :name="['config', field.name]"
        :rules="configRules[field.name]"
      >
        <InputNumber
          v-model:value="editForm.config[field.name]"
          :min="0"
          :precision="field.type === 'BigDecimal' ? 2 : 0"
          class="w-full"
          placeholder="请输入"
        />
      </Form.Item>
      <Form.Item label="规则说明" name="description">
        <Textarea v-model:value="editForm.description" :rows="3" placeholder="选填" />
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
