<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  PayChannelConfig,
  PayChannelConfigField,
  PayChannelConfigFieldMeta,
  PayChannelDTO,
  PayChannelFeature,
  PayChannelScene,
  PayChannelType,
  PayChannelTypeOption,
  PayChannelUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Checkbox,
  Divider,
  Empty,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Switch,
} from 'ant-design-vue';

import {
  getPayChannelDetailApi,
  getPayChannelTypeOptions,
  getPayChannelWebOptions,
  resolvePayChannelConfigFields,
  upsertPayChannelApi,
} from '#/api';

/** 编辑时的渠道 ID，不传或为空表示新增 */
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

interface ChannelForm {
  /** 渠道编码（创建后不可修改） */
  code?: string;
  /** 渠道参数（key 与后端参数类字段名一致） */
  config: Record<string, any>;
  /** 渠道说明 */
  description?: string;
  /** 已启用的特性 */
  features: PayChannelFeature[];
  /** 渠道 ID（编辑态） */
  id?: number;
  /** 渠道名称 */
  name: string;
  /** 优先级，数值越大越优先 */
  priority: number;
  /** 支付场景（创建后不可修改） */
  scene?: PayChannelScene;
  /** 状态 */
  status: EnableStatus;
  /** 绑定终端号 */
  terminalNo?: string;
  /** 渠道类型（创建后不可修改） */
  type?: PayChannelType;
}

const editForm = reactive<ChannelForm>({
  name: '',
  code: undefined,
  type: undefined,
  scene: undefined,
  terminalNo: undefined,
  description: undefined,
  priority: 0,
  status: 'ENABLE',
  features: [],
  config: {},
});

/** 详情回填的原始渠道参数：提交时作为基底，避免丢失未渲染的字段 */
let originalConfig: PayChannelConfig = {};

/** 渠道类型 / 场景 / 状态 / 特性字典 */
const typeOptions = ref<PayChannelTypeOption[]>([]);
const sceneOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 按当前渠道类型动态渲染的参数表单字段 */
const configFields = computed<
  Array<PayChannelConfigField & { meta: PayChannelConfigFieldMeta }>
>(() => resolvePayChannelConfigFields(editForm.type, typeOptions.value));

/** 当前类型对应的参数类名（仅用于提示） */
const configClassName = computed(
  () =>
    typeOptions.value.find((item) => item.code === editForm.type)?.ext
      ?.configClass ?? '',
);

/** 编码 / 类型 / 场景创建后不可修改，仅新增时校验必填 */
const formRules = computed<Record<string, RuleObject[]>>(() => ({
  name: [{ required: true, message: '请输入渠道名称', trigger: 'blur' }],
  code: isEdit.value
    ? []
    : [{ required: true, message: '请输入渠道编码', trigger: 'blur' }],
  type: isEdit.value
    ? []
    : [{ required: true, message: '请选择渠道类型', trigger: 'change' }],
  scene: isEdit.value
    ? []
    : [{ required: true, message: '请选择支付场景', trigger: 'change' }],
}));

/** 单个渠道参数字段的校验规则（与后端各参数类 check() 对齐） */
function configRules(
  field: PayChannelConfigField & { meta: PayChannelConfigFieldMeta },
): RuleObject[] {
  const rules: RuleObject[] = [];
  if (field.meta.required) {
    rules.push({
      required: true,
      message: `请填写${field.meta.label}`,
      trigger: field.meta.bool ? 'change' : 'blur',
    });
  }
  if (field.name === 'apiV3Key') {
    rules.push({
      len: 32,
      message: 'APIv3 密钥必须为 32 位',
      trigger: 'blur',
    });
  }
  if (field.name === 'signKey') {
    rules.push({
      min: 8,
      message: '签名密钥长度不能小于 8 位',
      trigger: 'blur',
    });
  }
  return rules;
}

/** 清空渠道参数并按类型写入默认值 */
function resetConfig(type?: PayChannelType) {
  Object.keys(editForm.config).forEach((key) => {
    delete editForm.config[key];
  });
  // 模拟渠道默认下单即成功，便于本地联调
  if (type === 'MOCK') {
    editForm.config.autoSuccess = true;
  }
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.type = undefined;
  editForm.scene = undefined;
  editForm.terminalNo = undefined;
  editForm.description = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  editForm.features = [];
  originalConfig = {};
  resetConfig();
}

/** 渠道类型变化（仅新增态可切换）：参数结构随类型变化，需重置参数 */
function handleTypeChange(value: unknown) {
  if (isEdit.value) {
    return;
  }
  resetConfig(value as PayChannelType | undefined);
}

/** 加载字典（只请求一次，失败由各字典内置兜底） */
async function loadOptions() {
  const [groups, types] = await Promise.all([
    getPayChannelWebOptions(),
    getPayChannelTypeOptions(),
  ]);
  typeOptions.value = types;
  sceneOptions.value = groups.scenes ?? [];
  statusOptions.value = groups.statuses ?? [];
  featureOptions.value = groups.features ?? [];
}

/** 详情回填 */
function fillForm(detail: PayChannelDTO) {
  editForm.id = detail.id;
  editForm.name = detail.name ?? '';
  editForm.code = detail.code || undefined;
  editForm.type = detail.type;
  editForm.scene = detail.scene;
  editForm.terminalNo = detail.terminalNo || undefined;
  editForm.description = detail.description || undefined;
  editForm.priority = detail.priority ?? 0;
  editForm.status = detail.status ?? 'ENABLE';
  editForm.features = detail.features ?? [];
  originalConfig = (detail.config ?? {}) as PayChannelConfig;
  editForm.config = { ...originalConfig } as Record<string, any>;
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
      const detail = await getPayChannelDetailApi(id as number);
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
 * 组装提交用的渠道参数：只保留表单渲染的字段，空值按「未配置」处理
 * @description 布尔字段必须显式提交 false；必填字段由表单校验兜底，不会为空
 */
function buildConfig(): PayChannelConfig {
  const config: PayChannelConfig = { ...originalConfig };
  for (const field of configFields.value) {
    const raw = editForm.config[field.name];
    if (field.meta.bool) {
      config[field.name] = raw === true;
      continue;
    }
    const value = typeof raw === 'string' ? raw.trim() : raw;
    if (value === undefined || value === null || value === '') {
      // 可选字段留空即视为未配置，不写入以免覆盖为空串
      delete config[field.name];
      continue;
    }
    config[field.name] = value;
  }
  return config;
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
    const params: PayChannelUpsertParams = {
      name: editForm.name.trim(),
      description: editForm.description?.trim() ?? '',
      priority: editForm.priority ?? 0,
      status: editForm.status,
      config: buildConfig(),
    };
    const terminalNo = editForm.terminalNo?.trim();
    if (terminalNo) {
      params.terminalNo = terminalNo;
    }
    // 特性位叠加语义：选中项启用，其余禁用，保证编辑后与表单一致
    const allFeatures = featureOptions.value.map(
      (item) => item.code as PayChannelFeature,
    );
    params.enabledFeatures = allFeatures.filter((code) =>
      editForm.features.includes(code),
    );
    params.disabledFeatures = allFeatures.filter(
      (code) => !editForm.features.includes(code),
    );

    if (isEdit.value && editForm.id) {
      // 编码 / 类型 / 场景创建后不可修改，更新时不提交
      params.id = editForm.id;
    } else {
      params.code = editForm.code?.trim();
      params.type = editForm.type;
      params.scene = editForm.scene;
    }
    await upsertPayChannelApi(params);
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
      message="渠道配置说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>渠道编码、渠道类型、支付场景创建后不可修改。</li>
          <li>
            渠道参数按类型动态生成，保存时后端会按对应参数类校验（密钥格式错误会直接报错）。
          </li>
          <li>
            一条渠道配置对应一个支付场景；绑定终端号的线下场景，建单可只传终端号反查渠道。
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
      <Form.Item label="渠道名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入渠道名称" />
      </Form.Item>
      <Form.Item label="渠道编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="如 wxpay-mini，下单时按此选择渠道"
        />
      </Form.Item>
      <Form.Item label="渠道类型" name="type">
        <Select
          v-model:value="editForm.type"
          :disabled="isEdit"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择渠道类型"
          @change="handleTypeChange"
        />
      </Form.Item>
      <Form.Item label="支付场景" name="scene">
        <Select
          v-model:value="editForm.scene"
          :disabled="isEdit"
          :options="
            sceneOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择支付场景"
        />
      </Form.Item>
      <Form.Item label="绑定终端号" name="terminalNo">
        <Input
          v-model:value="editForm.terminalNo"
          placeholder="选填，线下主扫 / 被扫场景绑定收银终端"
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数值越大越优先"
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
      <Form.Item label="特性" name="features">
        <Checkbox.Group
          v-model:value="editForm.features"
          :options="
            featureOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="渠道说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :rows="2"
          placeholder="请输入渠道说明"
        />
      </Form.Item>

      <Divider orientation="left">渠道参数</Divider>
      <Empty
        v-if="!editForm.type"
        description="请先选择渠道类型，参数表单将按类型动态生成"
      />
      <template v-else>
        <div v-if="configClassName" class="mb-3 text-xs text-text-tertiary">
          参数结构：{{ configClassName }}
        </div>
        <Form.Item
          v-for="field in configFields"
          :key="field.name"
          :label="field.meta.label"
          :name="['config', field.name]"
          :rules="configRules(field)"
        >
          <Switch
            v-if="field.meta.bool"
            v-model:checked="editForm.config[field.name]"
          />
          <Select
            v-else-if="field.values?.length"
            v-model:value="editForm.config[field.name]"
            :options="
              field.values.map((value) => ({ label: value, value }))
            "
            :placeholder="field.meta.placeholder"
          />
          <InputNumber
            v-else-if="field.meta.number"
            v-model:value="editForm.config[field.name]"
            class="w-full"
            :placeholder="field.meta.placeholder"
          />
          <Input.TextArea
            v-else-if="field.meta.textarea"
            v-model:value="editForm.config[field.name]"
            :auto-size="{ minRows: 4, maxRows: 10 }"
            :placeholder="field.meta.placeholder"
          />
          <Input
            v-else
            v-model:value="editForm.config[field.name]"
            :placeholder="field.meta.placeholder"
          />
        </Form.Item>
      </template>
    </Form>
  </Spin>
</template>
