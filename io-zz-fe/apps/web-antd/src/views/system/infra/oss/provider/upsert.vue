<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  OssProviderType,
  OssProviderUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Checkbox, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import {
  getOssProviderDetailApi,
  getOssProviderFeatureOptions,
  getOssProviderStatusOptions,
  getOssProviderTypeOptions,
  isLocalConfigType,
  isOssConfigType,
  upsertOssProviderApi,
} from '#/api';

/** 编辑时的服务商 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表）；isLocalCreate 表示本次为新增 Local 类型服务商 */
  success: [payload?: { isLocalCreate?: boolean }];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

/** 空值处理：空字符串统一转为 undefined */
const trimText = (value?: string) => value?.trim() || undefined;

const editFormRef = ref();
const editForm = reactive<{
  /** OssConfig：AccessKey */
  accessKey?: string;
  /** OssConfig：AccessSecret（新增必填；编辑留空表示保持不变） */
  accessSecret?: string;
  endpoint?: string;
  /** LocalConfig：本地文件存储根路径 */
  rootPath?: string;
  id?: number;
  /** 默认服务商（Feature.DEFAULT） */
  isDefault: boolean;
  priority: number;
  /** OssConfig：区域 */
  region?: string;
  status?: EnableStatus;
  type?: OssProviderType;
}>({
  type: undefined,
  endpoint: '',
  accessKey: '',
  accessSecret: '',
  region: '',
  priority: 100,
  status: 'ENABLE',
  isDefault: false,
});

/** 编辑模式下的原始配置（config 为整体字段，accessSecret 留空时用于保留原值） */
const originConfig = ref<Record<string, unknown>>({});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  type: [{ required: true, message: '请选择服务商类型', trigger: 'change' }],
};

/** 当前类型是否使用 OssConfig（MIN_IO / ALI_OSS） */
const useOssConfig = computed(() => isOssConfigType(editForm.type));
/** 当前类型是否使用 LocalConfig（LOCAL 本地文件，含 rootPath） */
const useLocalConfig = computed(() => isLocalConfigType(editForm.type));

/** OssConfig 字段规则：仅在使用 OssConfig 的类型下必填 */
const ossFieldRules = computed<Record<string, RuleObject[]>>(() => {
  if (!useOssConfig.value) {
    return { accessKey: [], accessSecret: [] };
  }
  return {
    accessKey: [{ required: true, message: '请输入 AccessKey', trigger: 'blur' }],
    // AccessSecret：新增必填；编辑留空表示保持不变
    accessSecret: isEdit.value
      ? []
      : [{ required: true, message: '请输入 AccessSecret', trigger: 'blur' }],
  };
});

/** LocalConfig 字段规则：仅在使用 LocalConfig 的类型下必填 */
const localFieldRules = computed<Record<string, RuleObject[]>>(() => {
  if (!useLocalConfig.value) {
    return { rootPath: [] };
  }
  return {
    rootPath: [{ required: true, message: '请输入本地文件存储根路径', trigger: 'blur' }],
  };
});

/** 状态/类型/特性下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 默认服务商选项文案（取特性字典中 DEFAULT 的名称） */
const defaultProviderLabel = computed(
  () =>
    featureOptions.value.find((item) => item.code === 'DEFAULT')?.name ??
    '默认服务商',
);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.type = undefined;
  editForm.endpoint = '';
  editForm.accessKey = '';
  editForm.accessSecret = '';
  editForm.region = '';
  editForm.rootPath = '';
  editForm.priority = 100;
  editForm.status = 'ENABLE';
  editForm.isDefault = false;
  originConfig.value = {};
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 新增模式无需回填
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getOssProviderDetailApi(id as number);
      const config = (detail.config ?? {}) as Record<string, unknown>;
      originConfig.value = config;
      editForm.id = detail.id;
      editForm.type = detail.type;
      editForm.endpoint = detail.endpoint ?? '';
      if (useOssConfig.value) {
        editForm.accessKey = (config.accessKey as string) ?? '';
        editForm.region = (config.region as string) ?? '';
      } else if (useLocalConfig.value) {
        editForm.rootPath = (config.rootPath as string) ?? '';
      }
      // AccessSecret 为敏感字段：不回填明文，留空表示保持不变
      editForm.accessSecret = '';
      editForm.priority = detail.priority ?? 100;
      editForm.status = detail.status ?? 'ENABLE';
      editForm.isDefault = Boolean(detail.features?.includes('DEFAULT'));
    } catch {
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getOssProviderStatusOptions().then((options) => {
  statusOptions.value = options;
});
getOssProviderTypeOptions().then((options) => {
  typeOptions.value = options;
});
getOssProviderFeatureOptions().then((options) => {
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
    // config 为整体字段（后端按 type 序列化），保存时会整体覆盖：
    // - MIN_IO / ALI_OSS → OssConfig；LOCAL → LocalConfig { rootPath }
    // - 编辑且 AccessSecret 留空时回填原始值，避免密钥被整体覆盖丢失
    const secret =
      trimText(editForm.accessSecret) ??
      (isEdit.value ? (originConfig.value.accessSecret as string) : undefined);
    const params: OssProviderUpsertParams = {
      type: editForm.type as OssProviderType,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      endpoint: trimText(editForm.endpoint) ?? '',
      config: useOssConfig.value
        ? {
            accessKey: trimText(editForm.accessKey) ?? '',
            region: trimText(editForm.region) ?? '',
            ...(secret ? { accessSecret: secret } : {}),
          }
        : useLocalConfig.value
          ? { rootPath: trimText(editForm.rootPath) ?? '' }
          : {},
      priority: editForm.priority,
      status: editForm.status as EnableStatus,
    };
    if (editForm.isDefault) {
      params.enabledFeatures = ['DEFAULT'];
    } else {
      params.disabledFeatures = ['DEFAULT'];
    }
    // 审计字段规范：新增/编辑不传创建人/时间、修改人/时间等任何审计字段，
    // 由后端从登录上下文注入（见 #/api/common 顶部约定）
    await upsertOssProviderApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success', { isLocalCreate: !isEdit.value && isLocalConfigType(editForm.type) });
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
      message="OSS 供应商说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>同一类型的服务商只维护一份配置（如 ALI_OSS），创建后类型不可变更。</li>
          <li>凭证等差异化参数收敛到「配置」中：MIN_IO / ALI_OSS 需填 AccessKey、AccessSecret、区域；本地文件需填写根路径（rootPath）。</li>
          <li>AccessSecret 为敏感信息：修改时留空表示保持不变。</li>
          <li>优先级数字越小越靠前；标记为默认服务商后，未指定类型时优先使用。</li>
          <li>桶配置与服务商分开维护，保存后请在列表操作列进入「桶配置」页面管理。</li>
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
      <Form.Item label="服务商类型" name="type">
        <Select
          v-model:value="editForm.type"
          :disabled="isEdit"
          placeholder="请选择服务商类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
        <template v-if="isEdit" #extra>同类型仅一份配置，创建后不可修改</template>
      </Form.Item>
      <Form.Item label="访问端点（endpoint）" name="endpoint">
        <Input
          v-model:value="editForm.endpoint"
          placeholder="如 https://oss-cn-hangzhou.aliyuncs.com（本地存储可不填）"
        />
      </Form.Item>

      <!-- 配置：结构由服务商类型决定 -->
      <template v-if="useOssConfig">
        <Form.Item label="AccessKey" name="accessKey" :rules="ossFieldRules.accessKey">
          <Input v-model:value="editForm.accessKey" placeholder="请输入 AccessKey" />
        </Form.Item>
        <Form.Item
          label="AccessSecret"
          name="accessSecret"
          :rules="ossFieldRules.accessSecret"
        >
          <Input
            v-model:value="editForm.accessSecret"
            placeholder="新增时必填；修改时留空表示保持不变"
          />
        </Form.Item>
        <Form.Item label="区域（region）" name="region">
          <Input v-model:value="editForm.region" placeholder="如 cn-hangzhou" />
        </Form.Item>
      </template>
      <template v-else-if="useLocalConfig">
        <Form.Item
          label="根路径（rootPath）"
          name="rootPath"
          :rules="localFieldRules.rootPath"
        >
          <Input v-model:value="editForm.rootPath" placeholder="本地文件存储根目录，如 /data/oss" />
        </Form.Item>
      </template>
      <Form.Item v-else label="服务商配置">
        <div class="text-sm text-muted-foreground">请先选择服务商类型</div>
      </Form.Item>

      <Form.Item label="优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数字越小优先级越高"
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
          设为{{ defaultProviderLabel }}（调用方未指定类型时选择它）
        </Checkbox>
      </Form.Item>
    </Form>
  </Spin>
</template>
