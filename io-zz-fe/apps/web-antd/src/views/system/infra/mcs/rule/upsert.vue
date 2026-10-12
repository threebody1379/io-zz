<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  McsPushType,
  McsRuleItem,
  McsRuleUpsertParams,
  SmsTemplateDTO,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  AutoComplete,
  Button,
  Form,
  Input,
  message,
  Select,
  Space,
  Spin,
} from 'ant-design-vue';

import {
  getMcsPushTypeOptions,
  getMcsRuleDetailApi,
  getMcsRuleStatusOptions,
  getSmsTemplateListApi,
  upsertMcsRuleApi,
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
  id?: number;
  items: McsRuleItem[];
  name?: string;
  status?: EnableStatus;
  templateContent?: string;
  title?: string;
}>({
  name: '',
  code: '',
  title: '',
  templateContent: '',
  items: [],
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入规则编码', trigger: 'blur' }],
  status: [{ required: true, message: '请选择规则状态', trigger: 'change' }],
};

const pushTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const statusOptionItems = computed(() =>
  statusOptions.value.map((item) => ({ label: item.name, value: item.code })),
);

/** 短信模板列表（SMS 渠道规则码候选，加载失败时允许手输） */
const smsTemplates = ref<SmsTemplateDTO[]>([]);
const smsTemplateSuggestions = computed(() =>
  smsTemplates.value.map((item) => ({
    label: `${item.name ?? ''}（${item.code ?? ''}）`,
    value: item.code ?? '',
  })),
);

/** 校验渠道行中未选渠道类型是否已占用 */
const usedPushTypes = computed(() => {
  const set = new Set<McsPushType>();
  for (const item of editForm.items) {
    if (item.pushType) {
      set.add(item.pushType);
    }
  }
  return set;
});

/** 添加一行渠道配置：优先补全未配置的渠道类型 */
function addItem() {
  const nextType = (['SMS', 'INBOX'] as McsPushType[]).find(
    (type) => !usedPushTypes.value.has(type),
  );
  editForm.items.push({
    pushType: nextType,
    ruleCode: undefined,
    status: 'ENABLE',
  });
}

function removeItem(index: number) {
  editForm.items.splice(index, 1);
}

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.title = '';
  editForm.templateContent = '';
  editForm.items = [];
  editForm.status = 'ENABLE';
}

/** 收拢渠道行：忽略未选渠道的空行 */
function normalizeItems(): McsRuleItem[] {
  return editForm.items
    .filter((item) => item.pushType)
    .map((item) => ({
      pushType: item.pushType,
      ruleCode: trimText(item.ruleCode),
      status: item.status ?? 'ENABLE',
    }));
}

/** 渠道配置本地校验（不满足则提示并返回 false） */
function validateItems(): boolean {
  const items = normalizeItems();
  if (items.length === 0) {
    // 允许保存空渠道，但给出提示（规则将不会投递任何渠道）
    message.warning('尚未配置推送渠道，消息将不会被实际投递');
    return true;
  }
  const seen = new Set<McsPushType>();
  for (const item of items) {
    if (seen.has(item.pushType as McsPushType)) {
      message.warning(`推送渠道「${item.pushType}」重复配置，请检查渠道配置`);
      return false;
    }
    seen.add(item.pushType as McsPushType);
    if (item.pushType === 'SMS' && !item.ruleCode) {
      message.warning('短信渠道需配置短信模板编码（渠道侧规则码）');
      return false;
    }
  }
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
      const detail = await getMcsRuleDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.title = detail.title ?? '';
      editForm.templateContent = detail.templateContent ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.items = (detail.items ?? []).map((item) => ({
        pushType: item.pushType,
        ruleCode: item.ruleCode,
        status: item.status ?? 'ENABLE',
      }));
    } catch {
      message.error('消息规则详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMcsPushTypeOptions().then((options) => {
  pushTypeOptions.value = options;
});
getMcsRuleStatusOptions().then((options) => {
  statusOptions.value = options;
});
/** 短信模板候选（供短信渠道规则码联想；失败不阻塞表单） */
getSmsTemplateListApi({ status: 'ENABLED', limitSize: 200 })
  .then((list) => {
    smsTemplates.value = list ?? [];
  })
  .catch(() => {
    smsTemplates.value = [];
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
  if (!validateItems()) {
    return false;
  }
  saving.value = true;
  try {
    const params: McsRuleUpsertParams = {
      name: trimText(editForm.name) ?? '',
      code: trimText(editForm.code) ?? '',
      title: trimText(editForm.title),
      templateContent: trimText(editForm.templateContent),
      status: editForm.status as EnableStatus,
      items: normalizeItems(),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertMcsRuleApi(params);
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
      message="消息推送规则说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>规则编码（code）唯一，业务方发送消息时通过编码定位规则；创建后编码不可变更。</li>
          <li>标题/内容模板支持 ${param} 占位，发送消息时以模板参数渲染。</li>
          <li>渠道配置为整存整取：短信渠道需选择已启用的短信模板编码；站内信渠道无需渠道侧规则码。</li>
          <li>规则状态为 DISABLE 时，禁止按该规则发送消息；渠道开关控制该渠道是否参与投递。</li>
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
        <Input v-model:value="editForm.name" placeholder="如 订单发货通知" />
      </Form.Item>
      <Form.Item
        label="规则编码"
        name="code"
        :extra="isEdit ? '编码唯一且创建后不可修改' : undefined"
      >
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="唯一编码，如 ORDER_SHIPPED"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择规则状态"
          :options="statusOptionItems"
        />
      </Form.Item>
      <Form.Item label="标题模板" name="title">
        <Input v-model:value="editForm.title" placeholder="支持 ${param} 占位，如 您的订单已发货" />
      </Form.Item>
      <Form.Item label="内容模板" name="templateContent">
        <Input.TextArea
          v-model:value="editForm.templateContent"
          :auto-size="{ minRows: 4, maxRows: 8 }"
          placeholder="消息内容模板，支持 ${param} 占位，如 您好 ${username}，订单 ${orderNo} 已发货。"
        />
      </Form.Item>
      <Form.Item label="渠道配置">
        <div class="flex w-full flex-col gap-3">
          <div
            v-for="(item, index) in editForm.items"
            :key="index"
            class="rounded-md border border-border p-3"
          >
            <div class="flex items-center gap-2">
              <Select
                v-model:value="item.pushType"
                class="!w-[120px]"
                placeholder="推送渠道"
                :options="pushTypeOptions.map((option) => ({ label: option.name, value: option.code }))"
              />
              <AutoComplete
                v-if="item.pushType === 'SMS'"
                v-model:value="item.ruleCode"
                allow-clear
                class="!w-[220px]"
                placeholder="短信模板编码"
                :options="smsTemplateSuggestions"
              />
              <Input
                v-else
                :disabled="item.pushType !== 'INBOX'"
                class="!w-[220px]"
                placeholder="站内信无需渠道侧规则码"
                value="站内信无需配置"
              />
              <Select
                v-model:value="item.status"
                class="!w-[100px]"
                placeholder="渠道开关"
                :options="statusOptionItems"
              />
              <Button size="small" type="link" @click="removeItem(index)">删除</Button>
            </div>
            <div
              v-if="item.pushType === 'SMS'"
              class="mt-1 text-xs text-text-tertiary"
            >
              短信渠道规则码 = 短信模板编码（可输入已启用模板编码或从联想中选取）
            </div>
          </div>
          <Space>
            <Button size="small" type="dashed" @click="addItem">+ 添加渠道</Button>
          </Space>
        </div>
        <template #extra>
          <div class="text-xs text-text-tertiary">
            至少配置一个启用渠道消息才会被实际投递；同一种推送渠道仅保留一行。
          </div>
        </template>
      </Form.Item>
    </Form>
  </Spin>
</template>
