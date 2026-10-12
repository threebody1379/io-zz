<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EmailRuleStatus,
  EmailRuleUpsertParams,
  RateLimitRule,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Checkbox,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Spin,
} from 'ant-design-vue';

import {
  getEmailProviderListApi,
  getEmailRuleContentBuilderOptions,
  getEmailRuleDetailApi,
  getEmailRuleFeatureOptions,
  getEmailRuleStatusOptions,
  RATE_LIMIT_TIME_UNIT_OPTIONS,
  upsertEmailRuleApi,
} from '#/api';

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

const trimText = (value?: string) => value?.trim() || undefined;

const editForm = reactive<{
  code?: string;
  contentBuilder?: string;
  defaultRecipients?: string;
  defaultSubject?: string;
  id?: number;
  limitRule: RateLimitRule;
  name?: string;
  priority?: number;
  providerCode?: string;
  selectedFeatures: string[];
  status?: EmailRuleStatus;
  templateContent?: string;
}>({
  name: '',
  code: '',
  defaultSubject: '',
  providerCode: undefined,
  defaultRecipients: '',
  contentBuilder: undefined,
  templateContent: '',
  priority: 100,
  status: undefined,
  selectedFeatures: [],
  limitRule: {},
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入规则编码', trigger: 'blur' }],
  providerCode: [{ required: true, message: '请选择邮件供应商', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const providerOptions = ref<WebOption[]>([]);
const contentBuilderOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.defaultSubject = '';
  editForm.providerCode = undefined;
  editForm.defaultRecipients = '';
  editForm.contentBuilder = undefined;
  editForm.templateContent = '';
  editForm.priority = 100;
  editForm.status = undefined;
  editForm.limitRule = {};
  editForm.selectedFeatures = [];
}

/** 模板输入框原生元素引用（用于插入后恢复焦点与光标） */
const templateTextareaRef = ref();
/** 模板输入框失焦时记录的光标位置（null 表示未在输入框内操作过） */
const lastTemplateCursor = ref<null | number>(null);
/** 插入变量弹窗状态 */
const insertVarOpen = ref(false);
const variableName = ref('');

/** 打开插入变量弹窗 */
function openInsertVariable() {
  variableName.value = '';
  insertVarOpen.value = true;
}

/** 模板输入框失焦时记录光标位置，便于关闭弹窗后在光标处插入 */
function onTemplateContentBlur(event: FocusEvent) {
  const textarea = event.target as HTMLTextAreaElement | null;
  lastTemplateCursor.value =
    textarea && typeof textarea.selectionStart === 'number'
      ? textarea.selectionStart
      : null;
}

/**
 * 确认插入变量：校验变量名后，在模板内容光标处插入 ${变量名}
 * @returns 校验不通过返回 false，阻止弹窗关闭
 */
function handleInsertVariable(): boolean {
  const name = variableName.value.trim();
  if (!name) {
    message.warning('请输入变量名');
    return false;
  }
  if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(name)) {
    message.warning('变量名需以字母或下划线开头，且仅包含字母、数字、下划线');
    return false;
  }
  const snippet = `\${${name}}`;
  const current = editForm.templateContent ?? '';
  // 仅当用户操作过模板输入框时插入其记录的光标位置，否则追加到末尾
  const pos = lastTemplateCursor.value;
  const start =
    pos !== null && pos >= 0 && pos <= current.length ? pos : current.length;
  editForm.templateContent = `${current.slice(0, start)}${snippet}${current.slice(start)}`;
  lastTemplateCursor.value = null;
  insertVarOpen.value = false;
  // 弹窗关闭后把焦点移回模板输入框，光标定位在插入内容之后
  requestAnimationFrame(() => {
    const instance = templateTextareaRef.value as
      | undefined
      | { resizableTextArea?: { textArea?: HTMLTextAreaElement } };
    const textarea = instance?.resizableTextArea?.textArea;
    if (textarea) {
      textarea.focus();
      const cursor = start + snippet.length;
      textarea.setSelectionRange(cursor, cursor);
    }
  });
  return true;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getEmailRuleDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.defaultSubject = detail.defaultSubject ?? '';
      editForm.providerCode = detail.providerCode;
      editForm.defaultRecipients = detail.defaultRecipients ?? '';
      editForm.contentBuilder = detail.contentBuilder;
      editForm.templateContent = detail.templateContent ?? '';
      editForm.priority = detail.priority ?? 100;
      editForm.status = detail.status;
      editForm.limitRule = {
        permit: detail.limitRule?.permit,
        interval: detail.limitRule?.interval,
        timeUnit: detail.limitRule?.timeUnit,
      };
      editForm.selectedFeatures = detail.features ?? [];
    } catch {
      message.error('规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getEmailProviderListApi().then((list) => {
  providerOptions.value = list.map((item) => ({
    code: item.code ?? '',
    name: item.name ?? item.code ?? '',
  }));
});
getEmailRuleContentBuilderOptions().then((options) => {
  contentBuilderOptions.value = options;
});
getEmailRuleFeatureOptions().then((options) => {
  featureOptions.value = options;
});
getEmailRuleStatusOptions().then((options) => {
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
    const allFeatureCodes = featureOptions.value.map((item) => item.code);
    const enabledFeatures = editForm.selectedFeatures;
    const disabledFeatures = allFeatureCodes.filter(
      (code) => !enabledFeatures.includes(code),
    );
    const params: EmailRuleUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      defaultSubject: trimText(editForm.defaultSubject),
      providerCode: editForm.providerCode as string,
      defaultRecipients: trimText(editForm.defaultRecipients),
      contentBuilder: editForm.contentBuilder,
      templateContent: trimText(editForm.templateContent),
      priority: editForm.priority,
      status: editForm.status as EmailRuleStatus,
      limitRule:
        editForm.limitRule.permit !== undefined && editForm.limitRule.permit !== null
          ? {
              permit: editForm.limitRule.permit,
              interval: editForm.limitRule.interval ?? 1,
              timeUnit: editForm.limitRule.timeUnit ?? 'Seconds',
            }
          : undefined,
      enabledFeatures: enabledFeatures.length ? enabledFeatures : undefined,
      disabledFeatures: disabledFeatures.length ? disabledFeatures : undefined,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertEmailRuleApi(params);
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
      message="邮件规则说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>规则编码（code）唯一，调用方发送邮件时通过 code 选择规则；创建后编码不可变更。</li>
          <li>供应商必填且必须已存在：规则通过该编码关联邮件供应商配置。</li>
          <li>优先级数值越小优先级越高；内容构建器决定模板内容语义。</li>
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
      <Form.Item label="规则名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 系统通知邮件" />
      </Form.Item>
      <Form.Item
        label="规则编码"
        name="code"
        :extra="isEdit ? '编码唯一且不可修改' : undefined"
      >
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="唯一编码，如 system-notify" />
      </Form.Item>
      <Form.Item label="邮件供应商" name="providerCode">
        <Select
          v-model:value="editForm.providerCode"
          placeholder="请选择供应商"
          :options="providerOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="默认主题" name="defaultSubject">
        <Input v-model:value="editForm.defaultSubject" placeholder="调用方未传 subject 时使用" />
      </Form.Item>
      <Form.Item label="默认收件人" name="defaultRecipients">
        <Input
          v-model:value="editForm.defaultRecipients"
          placeholder="逗号分隔，调用方未传 recipients 时使用"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="内容构建器" name="contentBuilder">
        <Select
          v-model:value="editForm.contentBuilder"
          placeholder="请选择内容构建器"
          :options="contentBuilderOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="模板内容" name="templateContent">
        <Input.TextArea
          ref="templateTextareaRef"
          v-model:value="editForm.templateContent"
          :auto-size="{ minRows: 3, maxRows: 8 }"
          placeholder="纯文本 / Freemarker 模板，具体语义由内容构建器决定"
          @blur="onTemplateContentBlur"
        />
        <template #extra>
          <div class="mt-1">
            <Button size="small" type="primary" ghost @click="openInsertVariable">
              插入变量
            </Button>
          </div>
        </template>
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <InputNumber v-model:value="editForm.priority" :min="0" class="w-full" placeholder="数值越小优先级越高" />
      </Form.Item>
      <Form.Item label="限流规则">
        <div class="flex flex-nowrap items-center gap-2 whitespace-nowrap">
          <span class="text-sm text-muted-foreground">每</span>
          <InputNumber
            v-model:value="editForm.limitRule.interval"
            :min="1"
            style="width: 88px"
            placeholder="间隔"
          />
          <Select
            v-model:value="editForm.limitRule.timeUnit"
            allow-clear
            style="width: 76px"
            placeholder="单位"
            :options="RATE_LIMIT_TIME_UNIT_OPTIONS.map((item) => ({ label: item.name, value: item.code }))"
          />
          <span class="text-sm text-muted-foreground">允许</span>
          <InputNumber
            v-model:value="editForm.limitRule.permit"
            :min="1"
            style="width: 88px"
            placeholder="次数"
          />
          <span class="text-sm text-muted-foreground">次</span>
        </div>
        <template #extra>限制同一规则的发送频率，留空允许次数表示不限制</template>
      </Form.Item>
      <Form.Item v-if="featureOptions.length" label="特性">
        <Checkbox.Group v-model:value="editForm.selectedFeatures">
          <Space direction="vertical">
            <Checkbox v-for="item in featureOptions" :key="item.code" :value="item.code">
              {{ item.name }}
            </Checkbox>
          </Space>
        </Checkbox.Group>
      </Form.Item>
    </Form>

    <!-- 插入变量弹窗 -->
    <Modal
      v-model:open="insertVarOpen"
      cancel-text="取消"
      ok-text="插入"
      title="插入变量"
      :width="480"
      @ok="handleInsertVariable"
    >
      <div class="mb-3 text-xs text-muted-foreground">
        输入变量名后，将在模板内容的光标位置插入
        <code class="text-[13px]">${变量名}</code>
        占位符；未在模板输入框内操作过则追加到末尾。
      </div>
      <div class="mb-1 text-sm">
        变量名<span class="text-red-500">*</span>
      </div>
      <Input
        v-model:value="variableName"
        allow-clear
        :maxlength="64"
        placeholder="如 username"
        @press-enter="handleInsertVariable"
      />
    </Modal>
  </Spin>
</template>
