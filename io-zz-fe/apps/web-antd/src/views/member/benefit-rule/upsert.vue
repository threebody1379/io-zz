<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberBenefitConfigField,
  MemberBenefitGrantType,
  MemberBenefitRuleDTO,
  MemberBenefitRuleTypeExt,
  MemberBenefitType,
  WebOption,
} from '#/api/member';
import type { StoreDTO } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Textarea,
} from 'ant-design-vue';

import {
  getMemberBenefitRuleDetailApi,
  getMemberBenefitRuleGrantTypeOptions,
  getMemberBenefitRuleStatusOptions,
  getMemberBenefitRuleTypeOptions,
  upsertMemberBenefitRuleApi,
} from '#/api/member';
import { getStoreListApi } from '#/api';

import {
  BENEFIT_RULE_CONFIG_FIELD_HINTS,
  BENEFIT_RULE_NUMBER_TYPES,
  BENEFIT_RULE_REQUIRED_CONFIG_FIELDS,
  BENEFIT_RULE_STORE_FIELDS,
  configFieldLabel,
} from './config-fields';

const props = defineProps<{
  /** 规则ID：有值表示修改，无值表示新增 */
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
  /** 规则配置（键为配置字段名，随 type 动态变化；值类型由字段元数据决定） */
  config: Record<string, any>;
  description: string;
  grantType?: MemberBenefitGrantType;
  id?: number;
  name: string;
  status?: EnableStatus;
  type?: MemberBenefitType;
  useLimit?: number;
  validDays?: number;
}>({
  name: '',
  type: undefined,
  grantType: undefined,
  description: '',
  config: {},
  validDays: 0,
  useLimit: 0,
  status: 'ENABLE',
});

const typeOptions = ref<WebOption[]>([]);
const grantTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 门店选项（配置字段含 storeId 时加载） */
const storeOptions = ref<StoreDTO[]>([]);

/** 当前类型对应的配置字段元数据（web-options types[].ext.fields） */
const configFields = computed<MemberBenefitConfigField[]>(() => {
  const type = typeOptions.value.find((item) => item.code === editForm.type);
  const fields = (type?.ext as MemberBenefitRuleTypeExt | undefined)?.fields;
  return Array.isArray(fields) ? fields : [];
});

/** 当前类型需要门店下拉的配置项 */
const hasStoreField = computed(() =>
  configFields.value.some((field) =>
    BENEFIT_RULE_STORE_FIELDS.includes(field.name),
  ),
);

/** 是否为数字型配置字段 */
function isNumberField(field: MemberBenefitConfigField) {
  return BENEFIT_RULE_NUMBER_TYPES.includes(field.type);
}

/**
 * 配置字段校验规则（必填字段随类型变化）
 * @description 嵌套字段的 Form.Item name 必须用数组路径，规则按字段逐项传入。
 */
const configRules = computed<Record<string, RuleObject[]>>(() => {
  const rules: Record<string, RuleObject[]> = {};
  const requiredFields =
    BENEFIT_RULE_REQUIRED_CONFIG_FIELDS[editForm.type ?? ''] ?? [];
  configFields.value.forEach((field) => {
    rules[field.name] = requiredFields.includes(field.name)
      ? [
          {
            message: `请输入${configFieldLabel(field.name)}`,
            required: true,
            trigger: 'blur',
          },
        ]
      : [];
  });
  return rules;
});

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  name: [{ message: '请输入规则名称', required: true, trigger: 'blur' }],
  type: [{ message: '请选择权益类型', required: true, trigger: 'change' }],
  grantType: [{ message: '请选择发放方式', required: true, trigger: 'change' }],
  status: [{ message: '请选择状态', required: true, trigger: 'change' }],
}));

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.type = undefined;
  editForm.grantType = undefined;
  editForm.description = '';
  editForm.config = {};
  editForm.validDays = 0;
  editForm.useLimit = 0;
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
      const detail: MemberBenefitRuleDTO = await getMemberBenefitRuleDetailApi(
        id as number,
      );
      editForm.id = detail.id;
      // 规则编码由后端自动生成，编辑时不可见、不可改
      editForm.name = detail.name ?? '';
      editForm.type = detail.type;
      editForm.grantType = detail.grantType;
      editForm.description = detail.description ?? '';
      editForm.validDays = detail.validDays ?? 0;
      editForm.useLimit = detail.useLimit ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
      const config: Record<string, any> = {};
      Object.entries(detail.config ?? {}).forEach(([key, value]) => {
        config[key] =
          typeof value === 'number' || typeof value === 'string'
            ? value
            : undefined;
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

/** 含门店字段时加载门店下拉（仅一次） */
watch(
  hasStoreField,
  async (need) => {
    if (!need || storeOptions.value.length > 0) return;
    try {
      storeOptions.value = await getStoreListApi({
        storeType: 'OFFLINE',
        status: 'ENABLE',
      });
    } catch {
      storeOptions.value = [];
    }
  },
  { immediate: true },
);

getMemberBenefitRuleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberBenefitRuleGrantTypeOptions().then((options) => {
  grantTypeOptions.value = options;
});
getMemberBenefitRuleStatusOptions().then((options) => {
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
  // 组装 config：按当前类型的字段全量提交，未填的可选项传 null（config 列为 json null 允许）
  const config: Record<string, unknown> = {};
  configFields.value.forEach((field) => {
    const value = editForm.config[field.name];
    if (value === undefined || value === null || value === '') {
      config[field.name] = null;
      return;
    }
    config[field.name] = isNumberField(field) ? Number(value) : value;
  });
  saving.value = true;
  try {
    await upsertMemberBenefitRuleApi({
      name: editForm.name,
      type: editForm.type as MemberBenefitType,
      grantType: editForm.grantType as MemberBenefitGrantType,
      description: editForm.description,
      config,
      // 表字段 NOT NULL DEFAULT 0：0 表示长期有效 / 不限次数，不传 null
      validDays: editForm.validDays ?? 0,
      useLimit: editForm.useLimit ?? 0,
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
    <Form
      ref="editFormRef"
      :label-col="{ span: 8 }"
      label-wrap
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 16 }"
    >
      <Form.Item label="规则名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入规则名称" />
      </Form.Item>
      <Form.Item
        label="权益类型"
        name="type"
        extra="类型决定下方配置项，创建后不建议变更"
      >
        <Select
          v-model:value="editForm.type"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择权益类型"
        />
      </Form.Item>
      <Form.Item label="发放方式" name="grantType">
        <Select
          v-model:value="editForm.grantType"
          :options="
            grantTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择发放方式"
        />
      </Form.Item>

      <!-- 按类型动态渲染的规则配置项 -->
      <Form.Item
        v-for="field in configFields"
        :key="field.name"
        :extra="BENEFIT_RULE_CONFIG_FIELD_HINTS[field.name]"
        :label="configFieldLabel(field.name)"
        :name="['config', field.name]"
        :rules="configRules[field.name]"
      >
        <Select
          v-if="BENEFIT_RULE_STORE_FIELDS.includes(field.name)"
          v-model:value="editForm.config[field.name]"
          allow-clear
          :options="
            storeOptions.map((item) => ({ label: item.name, value: item.id }))
          "
          placeholder="请选择门店（留空不限门店）"
          show-search
          :filter-option="
            (input: string, option: any) => String(option.label).includes(input)
          "
        />
        <InputNumber
          v-else-if="isNumberField(field)"
          v-model:value="editForm.config[field.name]"
          class="w-full"
          placeholder="请输入"
        />
        <Input
          v-else
          v-model:value="editForm.config[field.name]"
          allow-clear
          placeholder="请输入"
        />
      </Form.Item>

      <Form.Item
        label="有效天数"
        name="validDays"
        extra="发放后多少天内有效，0 表示长期有效"
      >
        <InputNumber
          v-model:value="editForm.validDays"
          class="w-full"
          :min="0"
        />
      </Form.Item>
      <Form.Item
        label="次数上限"
        name="useLimit"
        extra="单个权益可使用次数，0 表示不限次数"
      >
        <InputNumber
          v-model:value="editForm.useLimit"
          class="w-full"
          :min="0"
        />
      </Form.Item>
      <Form.Item label="规则说明" name="description">
        <Textarea
          v-model:value="editForm.description"
          :rows="3"
          placeholder="选填"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择状态"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
