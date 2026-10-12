<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  RateLimitRule,
  SmsProviderDTO,
  SmsProviderMeta,
  SmsTemplateDTO,
  SmsTemplateStatus,
  SmsTemplateType,
  SmsTemplateUpsertParams,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref, watch } from 'vue';

import { IconifyIcon } from '@vben/icons';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Tooltip,
} from 'ant-design-vue';

import {
  getSmsProviderListApi,
  getSmsTemplateDetailApi,
  getSmsTemplateStatusOptions,
  getSmsTemplateTypeOptions,
  RATE_LIMIT_TIME_UNIT_OPTIONS,
  upsertSmsTemplateApi,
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

interface ProviderRow {
  code?: string;
  msgCode?: string;
  signName?: string;
  priority?: number;
}

const editForm = reactive<{
  code?: string;
  content?: string;
  id?: number;
  limitRule: RateLimitRule;
  maxRetryCount?: number;
  name?: string;
  providers: ProviderRow[];
  status?: SmsTemplateStatus;
  type?: SmsTemplateType;
}>({
  name: '',
  code: '',
  type: undefined,
  status: undefined,
  content: '',
  providers: [],
  maxRetryCount: 0,
  limitRule: {},
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入模板名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入模板编码', trigger: 'blur' }],
  type: [{ required: true, message: '请选择模板类型', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  content: [{ required: true, message: '请输入模板内容', trigger: 'blur' }],
};

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const providerOptions = ref<WebOption[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.type = undefined;
  editForm.status = undefined;
  editForm.content = '';
  editForm.providers = [];
  editForm.maxRetryCount = 0;
  editForm.limitRule = {};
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
      const detail: SmsTemplateDTO = await getSmsTemplateDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.type = detail.type;
      editForm.status = detail.status;
      editForm.content = detail.content ?? '';
      editForm.providers = (detail.providers ?? []).map((meta: SmsProviderMeta) => ({
        code: meta.code,
        msgCode: meta.msgCode,
        signName: meta.signName,
        priority: meta.priority,
      }));
      editForm.maxRetryCount = detail.maxRetryCount ?? 0;
      editForm.limitRule = {
        permit: detail.limitRule?.permit,
        interval: detail.limitRule?.interval,
        timeUnit: detail.limitRule?.timeUnit,
      };
    } catch {
      message.error('模板详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

function loadOptions() {
  getSmsTemplateTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getSmsTemplateStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getSmsProviderListApi().then((list: SmsProviderDTO[]) => {
    providerOptions.value = list.map((item) => ({
      code: item.code ?? '',
      name: item.name ?? item.code ?? '',
    }));
  });
}

function addProvider() {
  editForm.providers.push({ code: undefined, msgCode: '', signName: '', priority: 100 });
}

function removeProvider(index: number) {
  editForm.providers.splice(index, 1);
}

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
    // 收集已选择供应商的行，并回填供应商名称便于展示
    const providers: SmsProviderMeta[] = [];
    for (const row of editForm.providers) {
      const code = trimText(row.code);
      if (!code) {
        continue;
      }
      const option = providerOptions.value.find((item) => item.code === code);
      providers.push({
        code,
        name: option?.name ?? code,
        msgCode: trimText(row.msgCode),
        signName: trimText(row.signName),
        priority: row.priority,
      });
    }
    const params: SmsTemplateUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      type: editForm.type as SmsTemplateType,
      status: editForm.status as SmsTemplateStatus,
      content: editForm.content,
      providers,
      maxRetryCount: editForm.maxRetryCount,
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
    await upsertSmsTemplateApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });

onMounted(loadOptions);
</script>

<template>
  <Spin :spinning="loading">
    <!-- 功能说明 -->
    <!-- 功能说明（字号下调，避免说明区抢占表单阅读重心） -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="短信模板说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>模板编码（code）唯一，业务侧发送时通过编码引用；创建后编码不可变更。</li>
          <li>模板内容按通道约定使用变量占位符（如 ${code}）；各供应商可绑定通道模板编码与短信签名。</li>
          <li>关联供应商按优先级（数值越小越优先）依次发送短信，直到发送成功或达到最大重试次数。</li>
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
      <Form.Item label="模板名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 登录验证码" />
      </Form.Item>
      <Form.Item label="模板编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="唯一编码，如 login_code">
          <template v-if="isEdit" #extra>编码唯一且不可修改</template>
        </Input>
      </Form.Item>
      <Form.Item label="模板类型" name="type">
        <Select
          v-model:value="editForm.type"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="模板内容" name="content">
        <Input.TextArea
          v-model:value="editForm.content"
          :rows="5"
          placeholder="请输入模板内容，如：您的验证码为 ${code}，5 分钟内有效"
        />
      </Form.Item>
      <Form.Item>
        <template #label>
          <span class="flex items-center gap-1">
            关联供应商
            <Tooltip title="按优先级从小到大依次尝试发送短信，直到发送成功或达到最大重试次数">
              <IconifyIcon class="cursor-help text-muted-foreground" icon="lucide:help-circle" />
            </Tooltip>
          </span>
        </template>
        <div class="space-y-2">
          <div
            v-for="(item, index) in editForm.providers"
            :key="index"
            class="flex items-center gap-1.5"
          >
            <Select
              v-model:value="item.code"
              allow-clear
              class="shrink-0"
              placeholder="供应商"
              style="width: 88px"
              :options="providerOptions.map((option) => ({ label: option.name, value: option.code }))"
            />
            <Input
              v-model:value="item.msgCode"
              allow-clear
              class="min-w-[72px] flex-1"
              placeholder="模板编码（可选）"
            />
            <Input
              v-model:value="item.signName"
              allow-clear
              class="min-w-[72px] flex-1"
              placeholder="签名（可选）"
            />
            <Tooltip title="优先级数值越小越优先">
              <InputNumber
                v-model:value="item.priority"
                :min="0"
                class="shrink-0"
                placeholder="优先级"
                style="width: 56px"
              />
            </Tooltip>
            <Button danger class="shrink-0" size="small" type="link" @click="removeProvider(index)">
              删除
            </Button>
          </div>
          <Button @click="addProvider">+ 添加供应商</Button>
        </div>
      </Form.Item>
      <Form.Item>
        <template #label>
          <span class="flex items-center gap-1">
            最大重试次数
            <Tooltip title="发送失败后按供应商优先级重试的总次数上限">
              <IconifyIcon class="cursor-help text-muted-foreground" icon="lucide:help-circle" />
            </Tooltip>
          </span>
        </template>
        <InputNumber v-model:value="editForm.maxRetryCount" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item>
        <template #label>
          <span class="flex items-center gap-1">
            限流规则
            <Tooltip title="限制同一模板的发送频率：每间隔时长内最多允许发送的次数，留空允许次数表示不限制">
              <IconifyIcon class="cursor-help text-muted-foreground" icon="lucide:help-circle" />
            </Tooltip>
          </span>
        </template>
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
      </Form.Item>
    </Form>
  </Spin>
</template>
