<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  UnitDimension,
  UnitUpsertParams,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getUnitDetailApi,
  getUnitDimensionOptions,
  getUnitStatusOptions,
  upsertUnitApi,
} from '#/api';

/** 编辑时的单位 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  code?: string;
  decimalPlaces?: number;
  dimension: UnitDimension;
  id?: number;
  name: string;
  status?: EnableStatus;
  symbol?: string;
}>({
  name: '',
  code: undefined,
  symbol: undefined,
  dimension: 'COUNT',
  decimalPlaces: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入单位名称', trigger: 'blur' }],
  dimension: [{ required: true, message: '请选择量纲', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 量纲 / 状态下拉选项（web-options 缓存，含内置兜底） */
const dimensionOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.symbol = undefined;
  editForm.dimension = 'COUNT';
  editForm.decimalPlaces = 0;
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
      const detail = await getUnitDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.symbol = detail.symbol || undefined;
      editForm.dimension = detail.dimension ?? 'COUNT';
      editForm.decimalPlaces = detail.decimalPlaces ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('计量单位详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getUnitDimensionOptions().then((options) => {
  dimensionOptions.value = options;
});
getUnitStatusOptions().then((options) => {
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
    // 审计字段不传，由后端从登录上下文注入
    const params: UnitUpsertParams = {
      name: editForm.name.trim(),
      dimension: editForm.dimension,
      decimalPlaces: editForm.decimalPlaces ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code?.trim()) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code.trim();
    }
    if (editForm.symbol?.trim()) {
      params.symbol = editForm.symbol.trim();
    }
    await upsertUnitApi(params);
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
      message="计量单位说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>单位编码创建后不可修改，留空由系统按 MD_UNIT 场景自动生成。</li>
          <li>量纲决定可换算范围：辅助单位与基础单位的量纲必须一致。</li>
          <li>被物料设为基础单位或被换算行引用时，后端将拒绝禁用与修改量纲。</li>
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
      <Form.Item label="单位名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入单位名称，如 千克" />
      </Form.Item>
      <Form.Item label="单位编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="如 KG / PCS，留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="单位符号" name="symbol">
        <Input v-model:value="editForm.symbol" placeholder="如 kg / pcs" />
      </Form.Item>
      <Form.Item label="量纲" name="dimension">
        <Select
          v-model:value="editForm.dimension"
          placeholder="请选择量纲"
          :options="
            dimensionOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="数量小数位" name="decimalPlaces">
        <InputNumber
          v-model:value="editForm.decimalPlaces"
          class="w-full"
          :max="6"
          :min="0"
          placeholder="0 表示整数，最多 6 位小数"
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
    </Form>
  </Spin>
</template>
