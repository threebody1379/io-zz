<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CouponConfigField,
  CouponGrantType,
  CouponTemplateDTO,
  CouponTemplateType,
  EnableStatus,
  WebOption,
} from '#/api/member';

import { computed, reactive, ref, watch } from 'vue';

import {
  DatePicker,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Textarea,
} from 'ant-design-vue';

import {
  getCouponGrantTypeOptions,
  getCouponTemplateDetailApi,
  getCouponTemplateStatusOptions,
  getCouponTemplateTypeOptions,
  upsertCouponTemplateApi,
} from '#/api/member';
import { DATE_TIME_FORMAT_ISO } from '#/utils/time';

import {
  COUPON_CONFIG_FIELD_HINTS,
  COUPON_CONFIG_FIELDS_BY_TYPE,
  COUPON_REQUIRED_CONFIG_FIELDS,
  couponConfigFieldLabel,
} from '../coupon/config-fields';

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
  config: Record<string, number | undefined>;
  description: string;
  grantEndTime?: string;
  grantStartTime?: string;
  grantType?: CouponGrantType;
  id?: number;
  name: string;
  perMemberLimit: number;
  status?: EnableStatus;
  totalCount: number;
  type?: CouponTemplateType;
  validDays: number;
}>({
  config: {},
  description: '',
  grantType: 'MANUAL',
  name: '',
  perMemberLimit: 0,
  status: 'ENABLE',
  totalCount: 0,
  type: undefined,
  validDays: 0,
});

const typeOptions = ref<WebOption[]>([]);
const grantTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 当前类型对应的配置字段元数据（web-options types[].ext.fields） */
const configFields = computed<CouponConfigField[]>(() => {
  const type = typeOptions.value.find((item) => item.code === editForm.type);
  const fields = type?.ext?.fields;
  if (Array.isArray(fields) && fields.length > 0) {
    return fields as CouponConfigField[];
  }
  return (
    COUPON_CONFIG_FIELDS_BY_TYPE[editForm.type as CouponTemplateType] ?? []
  );
});

/**
 * 配置字段校验：必填字段按后端 checkConfig 约束校验，可选字段允许 0 / 留空。
 * 嵌套字段须用数组路径绑定（'config.x' 不会按点号拆分 model）。
 */
const configRules = computed<Record<string, RuleObject[]>>(() => {
  const rules: Record<string, RuleObject[]> = {};
  const requiredFields =
    COUPON_REQUIRED_CONFIG_FIELDS[editForm.type as CouponTemplateType] ?? [];
  configFields.value.forEach((field) => {
    const required = requiredFields.includes(field.name);
    const fieldRules: RuleObject[] = [];
    if (required) {
      fieldRules.push({
        required: true,
        message: `请输入${couponConfigFieldLabel(editForm.type, field)}`,
        trigger: 'blur',
      });
    }
    fieldRules.push({
      trigger: 'blur',
      validator: async (_rule, value: number | undefined) => {
        if (value === undefined || value === null) {
          return;
        }
        const num = Number(value);
        if (!Number.isFinite(num)) {
          throw new TypeError('请输入有效数值');
        }
        if (field.name === 'rate' && (num <= 0 || num >= 1)) {
          throw new Error('折扣率必须大于 0 且小于 1');
        }
        if (field.name === 'amount' && num <= 0) {
          throw new Error('抵扣金额必须大于 0');
        }
        if (num < 0) {
          throw new Error('数值不能小于 0');
        }
      },
    });
    rules[field.name] = fieldRules;
  });
  return rules;
});

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  name: [{ required: true, message: '请输入模板名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择券类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  grantEndTime: [
    {
      trigger: 'change',
      validator: async () => {
        if (
          editForm.grantStartTime &&
          editForm.grantEndTime &&
          editForm.grantEndTime < editForm.grantStartTime
        ) {
          throw new Error('可发放结束时间不能早于开始时间');
        }
      },
    },
  ],
}));

/** 后端返回的时间可能是空格分隔，DatePicker 的 value-format 要求 ISO 'T' 分隔 */
function normalizeIso(value?: string) {
  return value ? value.replace(' ', 'T') : undefined;
}

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.type = undefined;
  editForm.grantType = 'MANUAL';
  editForm.description = '';
  editForm.config = {};
  editForm.totalCount = 0;
  editForm.perMemberLimit = 0;
  editForm.validDays = 0;
  editForm.grantStartTime = undefined;
  editForm.grantEndTime = undefined;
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
      const detail: CouponTemplateDTO = await getCouponTemplateDetailApi(
        id as number,
      );
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.type = detail.type;
      editForm.grantType = detail.grantType ?? 'MANUAL';
      editForm.description = detail.description ?? '';
      editForm.totalCount = detail.totalCount ?? 0;
      editForm.perMemberLimit = detail.perMemberLimit ?? 0;
      editForm.validDays = detail.validDays ?? 0;
      editForm.grantStartTime = normalizeIso(detail.grantStartTime);
      editForm.grantEndTime = normalizeIso(detail.grantEndTime);
      editForm.status = detail.status ?? 'ENABLE';
      const config: Record<string, number | undefined> = {};
      Object.entries(detail.config ?? {}).forEach(([key, value]) => {
        if (value === null || value === undefined || value === '') return;
        const num = typeof value === 'number' ? value : Number(value);
        config[key] = Number.isFinite(num) ? num : undefined;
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
 * 类型切换时清空旧类型配置，避免把 A 类型的字段提交给 B 类型。
 * flush: 'sync' 保证详情回填先赋 type 再赋 config 时不会被误清空。
 */
watch(
  () => editForm.type,
  () => {
    editForm.config = {};
  },
  { flush: 'sync' },
);

getCouponTemplateTypeOptions().then((options) => {
  typeOptions.value = options;
});
getCouponGrantTypeOptions().then((options) => {
  grantTypeOptions.value = options;
});
getCouponTemplateStatusOptions().then((options) => {
  statusOptions.value = options;
});

/** 提交新增/修改（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  // 按当前类型字段全量提交 config，未填的可选项传 null
  const config: Record<string, unknown> = {};
  configFields.value.forEach((field) => {
    config[field.name] = editForm.config[field.name] ?? null;
  });

  const updateNullFields: string[] = [];
  if (isEdit.value) {
    if (!editForm.grantStartTime) updateNullFields.push('grantStartTime');
    if (!editForm.grantEndTime) updateNullFields.push('grantEndTime');
  }

  saving.value = true;
  try {
    await upsertCouponTemplateApi({
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      type: editForm.type as CouponTemplateType,
      grantType: editForm.grantType,
      description: editForm.description,
      config,
      totalCount: editForm.totalCount ?? 0,
      perMemberLimit: editForm.perMemberLimit ?? 0,
      validDays: editForm.validDays ?? 0,
      ...(editForm.grantStartTime
        ? { grantStartTime: editForm.grantStartTime }
        : {}),
      ...(editForm.grantEndTime ? { grantEndTime: editForm.grantEndTime } : {}),
      status: editForm.status,
      ...(updateNullFields.length > 0 ? { updateNullFields } : {}),
    });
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
      :label-col="{ span: 7 }"
      label-wrap
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item label="模板名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入模板名称" />
      </Form.Item>
      <Form.Item
        label="券类型"
        name="type"
        :extra="isEdit ? '切换类型后需重新填写该类型的配置' : undefined"
      >
        <Select
          v-model:value="editForm.type"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择券类型"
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

      <Form.Item
        v-for="field in configFields"
        :key="field.name"
        :extra="COUPON_CONFIG_FIELD_HINTS[`${editForm.type}.${field.name}`]"
        :label="couponConfigFieldLabel(editForm.type, field)"
        :name="['config', field.name]"
        :rules="configRules[field.name]"
      >
        <InputNumber
          v-model:value="editForm.config[field.name]"
          class="w-full"
          :min="0"
          :precision="field.name === 'rate' ? 4 : 2"
          placeholder="请输入"
        />
      </Form.Item>

      <Form.Item label="模板说明" name="description">
        <Textarea
          v-model:value="editForm.description"
          :rows="3"
          placeholder="选填"
        />
      </Form.Item>
      <Form.Item label="发行总量" name="totalCount" extra="0 表示不限">
        <InputNumber
          v-model:value="editForm.totalCount"
          class="w-full"
          :min="0"
          :precision="0"
        />
      </Form.Item>
      <Form.Item label="每人限领" name="perMemberLimit" extra="0 表示不限">
        <InputNumber
          v-model:value="editForm.perMemberLimit"
          class="w-full"
          :min="0"
          :precision="0"
        />
      </Form.Item>
      <Form.Item
        label="有效天数"
        name="validDays"
        extra="发放后有效天数，0 表示长期有效"
      >
        <InputNumber
          v-model:value="editForm.validDays"
          class="w-full"
          :min="0"
          :precision="0"
        />
      </Form.Item>
      <Form.Item label="可发放开始" name="grantStartTime" extra="留空表示不限">
        <DatePicker
          v-model:value="editForm.grantStartTime"
          class="w-full"
          placeholder="请选择开始时间"
          show-time
          :value-format="DATE_TIME_FORMAT_ISO"
        />
      </Form.Item>
      <Form.Item label="可发放结束" name="grantEndTime" extra="留空表示不限">
        <DatePicker
          v-model:value="editForm.grantEndTime"
          class="w-full"
          placeholder="请选择结束时间"
          show-time
          :value-format="DATE_TIME_FORMAT_ISO"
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
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
