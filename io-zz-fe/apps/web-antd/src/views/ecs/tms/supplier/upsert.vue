<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  LogisticsSupplierDTO,
  TmsSupplierConfig,
  TmsSupplierConfigField,
  TmsSupplierConfigFieldMeta,
  TmsSupplierType,
  TmsSupplierTypeOption,
  LogisticsSupplierUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Divider,
  Empty,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getLogisticsSupplierDetailApi,
  getTmsSupplierStatusOptions,
  getTmsSupplierTypeOptions,
  getTmsSupplierWebOptions,
  resolveTmsSupplierConfigFields,
  upsertLogisticsSupplierApi,
} from '#/api';

/** 编辑时的承运商 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填中标记 */
const loading = ref(false);
const saving = ref(false);

const formRef = ref();

interface SupplierForm {
  /** 承运商编码（创建后不可修改） */
  code?: string;
  /** 接入参数（key 与后端参数类字段名一致） */
  ext: Record<string, any>;
  /** 供应商说明 */
  description?: string;
  /** 承运商 ID（编辑态） */
  id?: number;
  /** 优先级，数值越小越优先（与列表排序一致） */
  priority: number;
  /** 状态 */
  status: EnableStatus;
  /** 承运商类型（创建后不可修改） */
  type?: TmsSupplierType;
}

const editForm = reactive<SupplierForm>({
  code: undefined,
  type: undefined,
  description: undefined,
  priority: 0,
  status: 'ENABLE',
  ext: {},
});

/** 详情回填的原始接入参数：提交时作为基底，避免丢失未渲染的字段 */
let originalExt: TmsSupplierConfig = {};

/** 承运商类型 / 状态字典 */
const typeOptions = ref<TmsSupplierTypeOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 按当前承运商类型动态渲染的接入参数字段 */
const configFields = computed<
  Array<TmsSupplierConfigField & { meta: TmsSupplierConfigFieldMeta }>
>(() => resolveTmsSupplierConfigFields(editForm.type, typeOptions.value));

/** 当前类型对应的参数类名（仅用于提示） */
const configClassName = computed(
  () =>
    typeOptions.value.find((item) => item.code === editForm.type)?.ext
      ?.configClass ?? '',
);

/** 编码 / 类型创建后不可修改，仅新增时校验必填 */
const formRules = computed<Record<string, RuleObject[]>>(() => ({
  code: isEdit.value
    ? []
    : [{ required: true, message: '请输入承运商编码', trigger: 'blur' }],
  type: isEdit.value
    ? []
    : [{ required: true, message: '请选择承运商类型', trigger: 'change' }],
}));

/** 单个接入参数字段的校验规则（与后端各参数类 check() 对齐） */
function configRules(
  field: TmsSupplierConfigField & { meta: TmsSupplierConfigFieldMeta },
): RuleObject[] {
  if (!field.meta.required) {
    return [];
  }
  return [
    {
      required: true,
      message: `请填写${field.meta.label}`,
      trigger: field.meta.bool ? 'change' : 'blur',
    },
  ];
}

/** 清空接入参数 */
function resetExt() {
  Object.keys(editForm.ext).forEach((key) => {
    delete editForm.ext[key];
  });
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = undefined;
  editForm.type = undefined;
  editForm.description = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  originalExt = {};
  resetExt();
}

/** 承运商类型变化（仅新增态可切换）：参数结构随类型变化，需重置参数 */
function handleTypeChange(value: unknown) {
  if (isEdit.value) {
    return;
  }
  resetExt();
  void value;
}

/** 加载字典（只请求一次，失败由各字典内置兜底） */
async function loadOptions() {
  const [groups, types] = await Promise.all([
    getTmsSupplierWebOptions(),
    getTmsSupplierTypeOptions(),
  ]);
  typeOptions.value = types;
  statusOptions.value = groups.statuses ?? [];
}

/** 详情回填 */
function fillForm(detail: LogisticsSupplierDTO) {
  editForm.id = detail.id;
  editForm.code = detail.code || undefined;
  editForm.type = detail.type;
  editForm.description = detail.description || undefined;
  editForm.priority = detail.priority ?? 0;
  editForm.status = detail.status ?? 'ENABLE';
  originalExt = (detail.ext ?? {}) as TmsSupplierConfig;
  editForm.ext = { ...originalExt } as Record<string, any>;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    loading.value = true;
    try {
      await loadOptions();
      if (!isEdit.value) {
        return;
      }
      const detail = await getLogisticsSupplierDetailApi(id as number);
      fillForm(detail);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 组装提交用的接入参数：只保留表单渲染的字段，空值按「未配置」处理
 * @description 布尔字段必须显式提交 false；必填字段由表单校验兜底，不会为空
 */
function buildExt(): TmsSupplierConfig {
  const ext: TmsSupplierConfig = { ...originalExt };
  for (const field of configFields.value) {
    const raw = editForm.ext[field.name];
    if (field.meta.bool) {
      ext[field.name] = raw === true;
      continue;
    }
    const value = typeof raw === 'string' ? raw.trim() : raw;
    if (value === undefined || value === null || value === '') {
      // 可选字段留空即视为未配置，不写入以免覆盖为空串
      delete ext[field.name];
      continue;
    }
    ext[field.name] = value;
  }
  return ext;
}

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  saving.value = true;
  try {
    const params: LogisticsSupplierUpsertParams = {
      description: editForm.description?.trim() ?? '',
      priority: editForm.priority ?? 0,
      status: editForm.status,
      ext: buildExt(),
    };
    if (isEdit.value && editForm.id) {
      // 编码 / 类型创建后不可修改，更新时不提交
      params.id = editForm.id;
    } else {
      params.code = editForm.code?.trim();
      params.type = editForm.type;
    }
    await upsertLogisticsSupplierApi(params);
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
      message="承运商配置说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>承运商编码、类型创建后不可修改。</li>
          <li>
            接入参数按类型动态生成，保存时后端会按对应参数类校验（如顺丰顾客编码/校验码必填）。
          </li>
          <li>
            模拟承运商（MOCK）不产生真实运单，仅本地联调使用；已接入适配器的类型才能自动发货与状态同步。
          </li>
        </ul>
      </template>
    </Alert>

    <Form
      ref="formRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="formRules"
      :wrapper-col="{ span: 18 }"
    >
      <Divider orientation="left">基本信息</Divider>
      <Form.Item label="承运商编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="如 SF，创建后不可修改"
        />
      </Form.Item>
      <Form.Item label="承运商类型" name="type">
        <Select
          v-model:value="editForm.type"
          :disabled="isEdit"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择承运商类型"
          @change="handleTypeChange"
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数值越小越优先"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :rows="2"
          placeholder="请输入承运商说明"
        />
      </Form.Item>

      <Divider orientation="left">接入参数</Divider>
      <Empty
        v-if="!editForm.type"
        description="请先选择承运商类型，参数表单将按类型动态生成"
      />
      <template v-else>
        <div v-if="configClassName" class="mb-3 text-xs text-text-tertiary">
          参数结构：{{ configClassName }}
        </div>
        <Form.Item
          v-for="field in configFields"
          :key="field.name"
          :label="field.meta.label"
          :name="['ext', field.name]"
          :rules="configRules(field)"
        >
          <Select
            v-if="field.values?.length"
            v-model:value="editForm.ext[field.name]"
            :options="field.values.map((value) => ({ label: value, value }))"
            :placeholder="field.meta.placeholder"
          />
          <InputNumber
            v-else-if="field.meta.number"
            v-model:value="editForm.ext[field.name]"
            class="w-full"
            :placeholder="field.meta.placeholder"
          />
          <Input.TextArea
            v-else-if="field.meta.textarea"
            v-model:value="editForm.ext[field.name]"
            :auto-size="{ minRows: 3, maxRows: 8 }"
            :placeholder="field.meta.placeholder"
          />
          <Input
            v-else
            v-model:value="editForm.ext[field.name]"
            :placeholder="field.meta.placeholder"
          />
        </Form.Item>
      </template>
    </Form>
  </Spin>
</template>
