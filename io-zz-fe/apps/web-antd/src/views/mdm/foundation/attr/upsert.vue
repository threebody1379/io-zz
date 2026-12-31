<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AttrOption,
  AttrType,
  AttrUpsertParams,
  AttrValueType,
  EnableStatus,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Switch,
} from 'ant-design-vue';

import {
  getAttrDetailApi,
  getAttrStatusOptions,
  getAttrTypeOptions,
  getAttrValueTypeOptions,
  upsertAttrApi,
} from '#/api';

/** 编辑时的属性 ID，不传或为空表示新增 */
const props = withDefaults(
  defineProps<{
    id?: number;
    attrType?: AttrType;
  }>(),
  { attrType: 'MATERIAL' },
);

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
  id?: number;
  isRequired?: boolean;
  name: string;
  options: AttrOption[];
  priority?: number;
  status?: EnableStatus;
  /** 属性域 */
  attrType: AttrType;
  /** 录入方式 */
  type: AttrValueType;
}>({
  name: '',
  code: undefined,
  attrType: props.attrType,
  type: 'INPUT',
  options: [],
  isRequired: false,
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入属性名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择录入方式', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 属性域 / 录入方式 / 状态下拉选项（web-options 缓存，含内置兜底） */
const domainOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 是否选项型属性（SELECT / MULTI_SELECT 才展示并必填候选项） */
const isOptionType = computed(
  () => editForm.type === 'SELECT' || editForm.type === 'MULTI_SELECT',
);

/** 新增候选项行 */
function addOption() {
  editForm.options.push({ value: '', label: '' });
}

/** 删除候选项行 */
function removeOption(index: number) {
  editForm.options.splice(index, 1);
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.attrType = props.attrType;
  editForm.type = 'INPUT';
  editForm.options = [];
  editForm.isRequired = false;
  editForm.priority = 0;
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
      const detail = await getAttrDetailApi(id as number, { type: props.attrType });
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.attrType = detail.type ?? props.attrType;
      editForm.type = detail.valueType ?? 'INPUT';
      editForm.options = (detail.options ?? []).map((item) => ({ ...item }));
      editForm.isRequired = detail.isRequired ?? false;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('属性详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getAttrTypeOptions().then((options) => {
  domainOptions.value = options;
});
getAttrValueTypeOptions().then((options) => {
  typeOptions.value = options;
});
getAttrStatusOptions().then((options) => {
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
  // 选项型属性必须有至少一个有效候选项（value 非空且不重复）
  const validOptions = editForm.options.filter((item) =>
    (item.value ?? '').toString().trim(),
  );
  if (isOptionType.value) {
    if (validOptions.length === 0) {
      message.warning('单选 / 多选属性至少需要配置一个候选项');
      return false;
    }
    const values = validOptions.map((item) => item.value.trim());
    if (new Set(values).size !== values.length) {
      message.warning('候选项值不能重复');
      return false;
    }
  }

  saving.value = true;
  try {
    const params: AttrUpsertParams = {
      name: editForm.name.trim(),
      type: editForm.attrType,
      valueType: editForm.type,
      isRequired: editForm.isRequired ?? false,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      // 非选项型必须传空数组，后端拒绝为它们配置候选项
      options: isOptionType.value
        ? validOptions.map((item) => ({
            value: item.value.trim(),
            label: (item.label ?? '').trim() || item.value.trim(),
          }))
        : [],
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code?.trim()) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code.trim();
    }
    await upsertAttrApi(params);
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
      message="属性说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>属性域（物料 / 供应商）创建后不可修改；编码留空由系统按对应域场景生成。</li>
          <li>单选 / 多选必须配置候选项；切换为非选项型后候选项会被清空。</li>
          <li>属性全局可用，不绑定分类；已有物料取值时后端将拒绝禁用。</li>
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
      <Form.Item label="属性名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入属性名称，如 包装形式" />
      </Form.Item>
      <Form.Item label="属性编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="属性域" name="attrType">
        <Select
          v-model:value="editForm.attrType"
          :disabled="isEdit"
          :options="
            domainOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="录入方式" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择录入方式"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>

      <Form.Item v-if="isOptionType" label="候选项">
        <div class="flex flex-col gap-2">
          <div
            v-for="(option, index) in editForm.options"
            :key="index"
            class="flex items-center gap-2"
          >
            <Input
              v-model:value="option.value"
              class="flex-1"
              placeholder="选项值（存储值，如 BOTTLE）"
            />
            <Input
              v-model:value="option.label"
              class="flex-1"
              placeholder="选项名称（展示名，如 瓶装）"
            />
            <Button danger size="small" @click="removeOption(index)">删除</Button>
          </div>
          <div>
            <Button size="small" type="dashed" @click="addOption">+ 新增候选项</Button>
          </div>
        </div>
      </Form.Item>

      <Form.Item label="是否必填" name="isRequired">
        <Switch v-model:checked="editForm.isRequired" />
        <span class="ml-2 text-xs text-text-tertiary">
          对该域下全部物料生效；分类不覆盖
        </span>
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          class="w-full"
          :min="0"
          placeholder="数字越小越靠前"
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
