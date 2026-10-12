<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CaptchaRuleDTO,
  CaptchaRuleStatus,
  CaptchaRuleType,
  CaptchaRuleUpsertParams,
  RateLimitRule,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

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
  getCaptchaRuleDetailApi,
  getCaptchaRuleStatusOptions,
  getCaptchaRuleTemplateOptions,
  getCaptchaRuleTypeOptions,
  RATE_LIMIT_TIME_UNIT_OPTIONS,
  upsertCaptchaRuleApi,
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
  digit?: number;
  expireSeconds?: number;
  id?: number;
  limitRule: RateLimitRule;
  status?: CaptchaRuleStatus;
  templateCode?: string;
  type?: CaptchaRuleType;
}>({
  code: '',
  type: undefined,
  templateCode: '',
  digit: 6,
  expireSeconds: 300,
  status: undefined,
  limitRule: {},
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入规则编码', trigger: 'blur' }],
  type: [{ required: true, message: '请选择发送类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 模板下拉选项（按发送类型加载：短信模板 / 邮件规则），支持再手动输入任意编码 */
const templateOptions = ref<WebOption[]>([]);
const templateLoading = ref(false);
const templateSearchText = ref('');

/** 模板下拉项：name（code），并将在列表之外的输入词作为可选项补入 */
const templateSelectOptions = computed(() => {
  const options = templateOptions.value.map((item) => ({
    label: item.name ? `${item.name}（${item.code}）` : item.code,
    value: item.code,
  }));
  const word = templateSearchText.value.trim();
  if (word && !options.some((item) => item.value === word)) {
    options.unshift({ label: word, value: word });
  }
  return options;
});

/** 模板输入提示：未选发送类型时引导先选类型 */
const templatePlaceholder = computed(() => {
  if (editForm.type === 'EMAIL') {
    return '搜索或输入邮件模板编码';
  }
  if (editForm.type === 'SMS') {
    return '搜索或输入短信模板编码';
  }
  return '请先选择发送类型';
});

/** 按发送类型加载模板下拉选项（带序号防竞态：快速切换类型时丢弃过期响应） */
let templateLoadSeq = 0;
async function loadTemplateOptions(type?: CaptchaRuleType) {
  const seq = ++templateLoadSeq;
  templateOptions.value = [];
  templateLoading.value = true;
  if (!type) {
    templateLoading.value = false;
    return;
  }
  try {
    const options = await getCaptchaRuleTemplateOptions(type);
    if (seq !== templateLoadSeq) {
      return;
    }
    templateOptions.value = options;
  } catch {
    if (seq !== templateLoadSeq) {
      return;
    }
    templateOptions.value = [];
    message.warning('模板列表加载失败，可直接手动输入模板编码');
  } finally {
    if (seq === templateLoadSeq) {
      templateLoading.value = false;
    }
  }
}

/** 切换发送类型：模板通道变化，清空已填编码并重新加载下拉 */
function handleTypeChange() {
  editForm.templateCode = '';
  templateSearchText.value = '';
  loadTemplateOptions(editForm.type);
}

/** 下拉收起时清理搜索词，避免残留影响下次回显 */
function handleTemplateDropdownVisible(open: boolean) {
  if (!open) {
    templateSearchText.value = '';
  }
}

/** 同步手动输入内容，用于将列表之外的编码补入候选项 */
function handleTemplateSearch(text: string) {
  templateSearchText.value = text ?? '';
}

/** 选中候选项后清理搜索词 */
function handleTemplateChange() {
  templateSearchText.value = '';
}

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.type = undefined;
  editForm.templateCode = '';
  editForm.digit = 6;
  editForm.expireSeconds = 300;
  editForm.status = undefined;
  editForm.limitRule = {};
  // 清理模板下拉状态（新增 / 切换编辑对象时避免残留）
  templateOptions.value = [];
  templateLoading.value = false;
  templateSearchText.value = '';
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
      const detail: CaptchaRuleDTO = await getCaptchaRuleDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code ?? '';
      editForm.type = detail.type;
      editForm.templateCode = detail.templateCode ?? '';
      editForm.digit = detail.digit ?? 6;
      editForm.expireSeconds = detail.expireSeconds ?? 300;
      editForm.status = detail.status;
      editForm.limitRule = {
        permit: detail.limitRule?.permit,
        interval: detail.limitRule?.interval,
        timeUnit: detail.limitRule?.timeUnit,
      };
      // 编辑回填后按当前发送类型加载模板下拉选项
      await loadTemplateOptions(editForm.type);
    } catch {
      message.error('规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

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
    const params: CaptchaRuleUpsertParams = {
      code: trimText(editForm.code) ?? '',
      type: editForm.type as CaptchaRuleType,
      templateCode: trimText(editForm.templateCode),
      digit: editForm.digit,
      expireSeconds: editForm.expireSeconds,
      status: editForm.status as CaptchaRuleStatus,
      limitRule:
        editForm.limitRule.permit !== undefined && editForm.limitRule.permit !== null
          ? {
              permit: editForm.limitRule.permit,
              interval: editForm.limitRule.interval ?? 1,
              timeUnit: editForm.limitRule.timeUnit ?? 'Seconds',
            }
          : undefined,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertCaptchaRuleApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });

onMounted(() => {
  getCaptchaRuleTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getCaptchaRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="验证码规则说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>规则编码（code）唯一，业务侧发送验证码时通过编码引用；创建后不可变更。</li>
          <li>
            发送类型决定模板下拉数据源：短信查询短信模板、邮件查询邮件规则（模板内容在规则内维护）；
            模板编码可下拉选择，也支持手动输入任意编码。
          </li>
          <li>limitRule 为发送频率 / 次数限制：每间隔时长内最多允许发送的次数（留空允许次数表示不限制）。</li>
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
      <Form.Item label="规则编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="唯一编码，如 login_captcha">
          <template v-if="isEdit" #extra>编码唯一且不可修改</template>
        </Input>
      </Form.Item>
      <Form.Item label="发送类型" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择发送类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          @change="handleTypeChange"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="模板编码" name="templateCode" extra="短信类型从短信模板选择、邮件类型从邮件规则选择；可搜索，也可直接输入任意编码">
        <Select
          v-model:value="editForm.templateCode"
          :allow-clear="true"
          :disabled="!editForm.type"
          :loading="templateLoading"
          :options="templateSelectOptions"
          :placeholder="templatePlaceholder"
          show-search
          @change="handleTemplateChange"
          @dropdown-visible-change="handleTemplateDropdownVisible"
          @search="handleTemplateSearch"
        />
      </Form.Item>
      <Form.Item label="验证码位数" name="digit">
        <InputNumber v-model:value="editForm.digit" :min="1" :max="12" class="w-full" />
      </Form.Item>
      <Form.Item label="有效秒数" name="expireSeconds">
        <InputNumber v-model:value="editForm.expireSeconds" :min="1" class="w-full" />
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
    </Form>
  </Spin>
</template>
