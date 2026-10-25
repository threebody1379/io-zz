<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GoodsBrandUpsertParams,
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
  getGoodsBrandDetailApi,
  getGoodsBrandStatusOptions,
  upsertGoodsBrandApi,
} from '#/api';

import ImageUploader from '#/components/uploader/ImageUploader.vue';

/** 编辑时的品牌 ID，不传或为空表示新增 */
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
  description?: string;
  firstLetter?: string;
  id?: number;
  logo?: string;
  name: string;
  priority?: number;
  status?: EnableStatus;
}>({
  name: '',
  code: undefined,
  logo: undefined,
  firstLetter: undefined,
  description: undefined,
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入品牌名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 状态下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.logo = undefined;
  editForm.firstLetter = undefined;
  editForm.description = undefined;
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
      const detail = await getGoodsBrandDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.logo = detail.logo || undefined;
      editForm.firstLetter = detail.firstLetter || undefined;
      editForm.description = detail.description || undefined;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('品牌详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getGoodsBrandStatusOptions().then((options) => {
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
    const params: GoodsBrandUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code;
    }
    // 可选字段：undefined 表示未改动；清空时传空串，才能真正覆盖后端旧值
    if (editForm.logo !== undefined) params.logo = editForm.logo;
    if (editForm.firstLetter !== undefined) params.firstLetter = editForm.firstLetter;
    if (editForm.description !== undefined) params.description = editForm.description;
    await upsertGoodsBrandApi(params);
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
      message="品牌说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>品牌编码创建后不可修改；首字母留空时取品牌名称首字母大写。</li>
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
      <Form.Item label="品牌名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入品牌名称" />
      </Form.Item>
      <Form.Item label="品牌编码" name="code">
        <!-- 品牌编码为业务标识，编辑模式不允许修改（同表单/角色约定） -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="首字母" name="firstLetter">
        <Input
          v-model:value="editForm.firstLetter"
          placeholder="留空取名称首字母大写，如 X"
        />
      </Form.Item>
      <Form.Item label="Logo" name="logo">
        <ImageUploader
          v-model="editForm.logo"
          biz-type="brand-logo"
          tip="上传图片（1:1 裁剪）后获得访问地址，保存时提交"
          upload-text="上传 Logo"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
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
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="品牌描述" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :rows="2"
          placeholder="请输入品牌描述"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
