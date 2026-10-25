<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GoodsAttrScope,
  GoodsAttrType,
  GoodsAttrUpsertParams,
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
} from 'ant-design-vue';

import {
  getGoodsAttrDetailApi,
  getGoodsAttrScopeOptions,
  getGoodsAttrStatusOptions,
  getGoodsAttrTypeOptions,
  upsertGoodsAttrApi,
} from '#/api';

/** 编辑时的属性 ID，不传或为空表示新增 */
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
  id?: number;
  name: string;
  options: WebOption[];
  priority?: number;
  scopes: GoodsAttrScope[];
  status?: EnableStatus;
  type?: GoodsAttrType;
}>({
  name: '',
  code: undefined,
  type: 'INPUT',
  options: [],
  scopes: [],
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入属性名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择录入方式', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 状态下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);
/** 录入方式下拉选项 */
const typeOptions = ref<WebOption[]>([]);
/** 适用范围下拉选项（可多选） */
const scopeOptions = ref<WebOption[]>([]);

/** 是否选项型属性（SELECT / MULTI_SELECT 才展示并必填选项） */
const isOptionType = computed(
  () => editForm.type === 'SELECT' || editForm.type === 'MULTI_SELECT',
);

/** 录入方式变更：切离选项型时清空选项，避免脏数据落库 */
watch(
  () => editForm.type,
  (type) => {
    if (type !== 'SELECT' && type !== 'MULTI_SELECT') {
      editForm.options = [];
    }
  },
);

/** 新增选项行 */
function addOption() {
  editForm.options.push({ code: '', name: '' });
}

/** 删除选项行 */
function removeOption(index: number) {
  editForm.options.splice(index, 1);
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.type = 'INPUT';
  editForm.options = [];
  editForm.scopes = [];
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
      const detail = await getGoodsAttrDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.type = detail.type ?? 'INPUT';
      editForm.options = (detail.options ?? []).map((e) => ({ ...e }));
      editForm.scopes = detail.scopes ?? [];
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

getGoodsAttrStatusOptions().then((options) => {
  statusOptions.value = options;
});
getGoodsAttrTypeOptions().then((options) => {
  typeOptions.value = options;
});
getGoodsAttrScopeOptions().then((options) => {
  scopeOptions.value = options;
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
  // 选项型属性必须有至少一个有效选项（code 与 name 均非空）
  if (isOptionType.value) {
    const valid = editForm.options.filter(
      (o) => (o.code ?? '').toString().trim() && (o.name ?? '').trim(),
    );
    if (valid.length === 0) {
      message.warning('请至少填写一个有效选项（值与名称均不可为空）');
      return false;
    }
  }
  saving.value = true;
  try {
    const params: GoodsAttrUpsertParams = {
      name: editForm.name.trim(),
      type: editForm.type,
      scopes: editForm.scopes,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code;
    }
    // 选项仅在选择型时透传，并清理空行
    if (isOptionType.value) {
      params.options = editForm.options
        .filter((o) => (o.code ?? '').toString().trim() && (o.name ?? '').trim())
        .map((o) => ({ code: o.code?.toString().trim(), name: o.name?.trim() }));
    }
    await upsertGoodsAttrApi(params);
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
          <li>录入方式为「单选 / 多选」时必须配置选项；「手工录入」无需选项。</li>
          <li>适用范围可多选（分类 / SPU / SKU），表示该属性后续可挂载到的对象。</li>
          <li>属性编码创建后不可修改。</li>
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
        <Input v-model:value="editForm.name" placeholder="请输入属性名称，如 颜色、尺寸" />
      </Form.Item>
      <Form.Item label="属性编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="录入方式" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择录入方式"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>

      <!-- 选项仅在选择型（单选/多选）时展示 -->
      <Form.Item v-if="isOptionType" label="选项">
        <div class="flex flex-col gap-2">
          <div
            v-for="(opt, idx) in editForm.options"
            :key="idx"
            class="flex items-center gap-2"
          >
            <Input
              v-model:value="opt.code"
              class="flex-1"
              placeholder="选项值（存储值，如 red）"
            />
            <Input
              v-model:value="opt.name"
              class="flex-1"
              placeholder="选项名称（展示名，如 红色）"
            />
            <Button danger size="small" @click="removeOption(idx)">删除</Button>
          </div>
          <div>
            <Button size="small" type="dashed" @click="addOption">+ 新增选项</Button>
          </div>
        </div>
      </Form.Item>

      <Form.Item label="适用范围" name="scopes">
        <Select
          v-model:value="editForm.scopes"
          allow-clear
          mode="multiple"
          placeholder="请选择适用范围（可多选）"
          :options="scopeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
    </Form>
  </Spin>
</template>
