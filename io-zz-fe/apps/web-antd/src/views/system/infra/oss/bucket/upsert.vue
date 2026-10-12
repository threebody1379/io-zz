<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AlcType,
  EnableStatus,
  OssBucketUpsertParams,
  OssProviderDTO,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Checkbox, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import {
  getAlcTypeOptions,
  getOssBucketDetailApi,
  getOssBucketFeatureOptions,
  getOssBucketStatusOptions,
  getOssProviderListApi,
  getOssProviderTypeOptions,
  upsertOssBucketApi,
} from '#/api';

/** 编辑时的桶 ID，不传或为空表示新增 */
const props = defineProps<{
  /** 嵌入模式（供应商列表「桶配置」侧边栏）：所属服务商由父级固定，不可修改 */
  embedded?: boolean;
  id?: number;
  /** 所属服务商 ID（列表页当前服务商，新增时默认为它） */
  providerId?: number;
  /** 所属服务商名称（展示用，避免额外请求） */
  providerName?: string;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

/** 空值处理：空字符串统一转为 undefined */
const trimText = (value?: string) => value?.trim() || undefined;

/** 后缀列表：去空白、去重、转小写 */
function normalizeSuffixes(value?: string[]): string[] {
  return [
    ...new Set(
      (value ?? []).map((item) => item.trim().toLowerCase()).filter(Boolean),
    ),
  ];
}

/** 编辑回填时把字节转成 MB（保留两位小数） */
function toMb(limitFileSize?: number) {
  if (limitFileSize === undefined || limitFileSize === null || limitFileSize <= 0) {
    return 0;
  }
  return Math.round((limitFileSize / 1024 / 1024) * 100) / 100;
}

const editFormRef = ref();
const editForm = reactive<{
  alcType?: AlcType;
  alias: string;
  allowSuffix: string[];
  forbiddenSuffix: string[];
  id?: number;
  /** 默认桶（Feature.DEFAULT） */
  isDefault: boolean;
  limitFileSizeMb?: number;
  name: string;
  /** 优先级（数值越小优先级越高，多服务商时按此排序使用） */
  priority?: number;
  providerId?: number;
  status?: EnableStatus;
}>({
  providerId: undefined,
  name: '',
  alias: '',
  alcType: 'PRIVATE',
  status: 'ENABLE',
  priority: 100,
  limitFileSizeMb: 0,
  allowSuffix: [],
  forbiddenSuffix: [],
  isDefault: false,
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  alias: [{ required: true, message: '请输入桶别名', trigger: 'blur' }],
  name: [{ required: true, message: '请输入桶名称', trigger: 'blur' }],
  providerId: [{ required: true, message: '请选择所属服务商', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 服务商下拉选项 */
const providers = ref<OssProviderDTO[]>([]);
/** 服务商类型下拉选项（用于把 type 渲染为展示文本） */
const providerTypeOptions = ref<WebOption[]>([]);

/** 服务商 ID → 展示文本（provider 无 name 字段，按 type 的 desc 展示） */
function providerLabel(providerId?: number) {
  const provider = providers.value.find((item) => item.id === providerId);
  if (!provider?.type) {
    return providerId ? `#${providerId}` : '-';
  }
  const desc =
    providerTypeOptions.value.find((item) => item.code === provider.type)?.name ??
    provider.type;
  return `${desc}（#${providerId}）`;
}
/** 桶状态/访问权限/特性下拉选项 */
const statusOptions = ref<WebOption[]>([]);
const alcTypeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 默认桶选项文案 */
const defaultBucketLabel = computed(
  () =>
    featureOptions.value.find((item) => item.code === 'DEFAULT')?.name ?? '默认桶',
);

/** 重置为新增默认值 */
function resetForm(providerId?: number) {
  editForm.id = undefined;
  editForm.providerId = providerId;
  editForm.name = '';
  editForm.alias = '';
  editForm.alcType = 'PRIVATE';
  editForm.status = 'ENABLE';
  editForm.priority = 100;
  editForm.limitFileSizeMb = 0;
  editForm.allowSuffix = [];
  editForm.forbiddenSuffix = [];
  editForm.isDefault = false;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm(props.providerId);
    // 新增模式无需回填
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getOssBucketDetailApi(id as number);
      editForm.id = detail.id;
      // 嵌入模式下服务商锁定为进入时选中的服务商
      editForm.providerId = props.embedded ? props.providerId : detail.providerId;
      editForm.name = detail.name ?? '';
      editForm.alias = detail.alias ?? '';
      editForm.alcType = detail.alcType ?? 'PRIVATE';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.priority = detail.priority ?? 100;
      editForm.limitFileSizeMb = toMb(detail.limitFileSize);
      editForm.allowSuffix = [...(detail.allowSuffix ?? [])];
      editForm.forbiddenSuffix = [...(detail.forbiddenSuffix ?? [])];
      editForm.isDefault = Boolean(detail.features?.includes('DEFAULT'));
    } catch {
      message.error('桶详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getOssProviderListApi({ limitSize: 200 })
  .then((list) => {
    providers.value = list ?? [];
  })
  .catch(() => {
    providers.value = [];
  });
getOssProviderTypeOptions().then((options) => {
  providerTypeOptions.value = options;
});
getOssBucketStatusOptions().then((options) => {
  statusOptions.value = options;
});
getAlcTypeOptions().then((options) => {
  alcTypeOptions.value = options;
});
getOssBucketFeatureOptions().then((options) => {
  featureOptions.value = options;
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
    // 嵌入模式下服务商由父级固定，忽略表单中的值（Select 已禁用，此处再兜底一次）
    const providerId = props.embedded ? props.providerId : editForm.providerId;
    if (providerId === undefined) {
      message.error('缺少所属服务商 ID');
      return false;
    }
    const mb = editForm.limitFileSizeMb;
    // 提交语义（后端 updateById：null 忽略、空串/空数组会写入）：
    // - 后缀始终传数组（含空数组），表示清空为“不限制 / 无禁止”
    // - 特性位走 enabled/disabledFeatures 叠加：仅传其中一个集合，另一个不传
    const params: OssBucketUpsertParams = {
      providerId,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: trimText(editForm.name) ?? '',
      alias: trimText(editForm.alias) ?? '',
      allowSuffix: normalizeSuffixes(editForm.allowSuffix),
      forbiddenSuffix: normalizeSuffixes(editForm.forbiddenSuffix),
      limitFileSize:
        mb !== undefined && mb !== null && mb > 0 ? Math.round(mb * 1024 * 1024) : 0,
      alcType: editForm.alcType as AlcType,
      priority: editForm.priority ?? 0,
      status: editForm.status as EnableStatus,
    };
    if (editForm.isDefault) {
      params.enabledFeatures = ['DEFAULT'];
    } else {
      params.disabledFeatures = ['DEFAULT'];
    }
    // 审计字段规范：新增/编辑不传创建人/时间、修改人/时间等任何审计字段，
    // 由后端从登录上下文注入（见 #/api/common 顶部约定）
    await upsertOssBucketApi(params);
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
    <!-- 功能说明 -->
    <!-- 功能说明（字号下调，避免说明区抢占表单阅读重心） -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="桶配置说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>桶挂在服务商下，同服务商下桶别名（alias）唯一，上传时按别名选桶。</li>
          <li>已存在的桶不可改挂到其它服务商；如需调整请新建桶。</li>
          <li>优先级数值越小优先级越高，多服务商时按此排序使用（默认 100）。</li>
          <li>单文件大小上限以 MB 录入（0 表示不限制）；后缀不带点（如 jpg、png）。</li>
          <li>标记默认桶后，调用方未指定别名时选择该桶。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item label="所属服务商" name="providerId">
        <Select
          v-model:value="editForm.providerId"
          :disabled="isEdit || embedded"
          placeholder="请选择所属服务商"
          :options="providers.map((item) => ({ label: providerLabel(item.id), value: item.id }))"
        />
        <template v-if="embedded" #extra>由供应商列表进入，服务商固定为当前服务商</template>
        <template v-else-if="isEdit" #extra>桶所属服务商创建后不可修改</template>
      </Form.Item>
      <Form.Item label="桶别名" name="alias">
        <Input
          v-model:value="editForm.alias"
          placeholder="业务侧标识，如 avatar / receipt（同服务商唯一）"
        />
      </Form.Item>
      <Form.Item label="桶名称" name="name">
        <Input
          v-model:value="editForm.name"
          placeholder="云厂商中的实际桶名，如 my-bucket"
        />
      </Form.Item>
      <Form.Item label="访问权限" name="alcType">
        <Select
          v-model:value="editForm.alcType"
          :options="alcTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数值越小优先级越高（默认 100）"
        />
      </Form.Item>
      <Form.Item label="单文件大小上限（MB）" name="limitFileSizeMb">
        <InputNumber
          v-model:value="editForm.limitFileSizeMb"
          :min="0"
          :precision="2"
          class="w-full"
          placeholder="0 表示不限制"
        />
      </Form.Item>
      <Form.Item label="允许后缀" name="allowSuffix">
        <Select
          v-model:value="editForm.allowSuffix"
          mode="tags"
          :open="false"
          placeholder="如 jpg、png，无需加点，空表示不限制"
          :max-tag-count="8"
        />
      </Form.Item>
      <Form.Item label="禁止后缀" name="forbiddenSuffix">
        <Select
          v-model:value="editForm.forbiddenSuffix"
          mode="tags"
          :open="false"
          placeholder="如 exe、bat，无需加点，优先于允许后缀"
          :max-tag-count="8"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item :wrapper-col="{ span: 17, offset: 7 }">
        <Checkbox v-model:checked="editForm.isDefault">
          设为{{ defaultBucketLabel }}（调用方未指定别名时选择它）
        </Checkbox>
      </Form.Item>
    </Form>
    <div v-if="providerName" class="text-xs text-muted-foreground">
      当前服务商：{{ providerName }}
    </div>
  </Spin>
</template>
