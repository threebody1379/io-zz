<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  McsMsgUpsertParams,
  McsRuleDTO,
  AccountDTO,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getMcsMsgDetailApi,
  getMcsRuleListApi,
  getAccountPageApi,
  upsertMcsMsgApi,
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
  bizNo?: string;
  bizType?: string;
  content?: string;
  id?: number;
  mcsRuleId?: number;
  paramsText?: string;
  title?: string;
  userId?: number;
}>({
  mcsRuleId: undefined,
  userId: undefined,
  title: '',
  content: '',
  paramsText: '',
  bizType: undefined,
  bizNo: undefined,
});

/** 消息规则候选（来源规则下拉，含 title/templateContent 用于展示模板提示） */
const rules = ref<McsRuleDTO[]>([]);
const ruleOptions = computed(() =>
  rules.value.map((item) => ({
    label: `${item.name ?? ''}（${item.code ?? ''}）`,
    value: item.id,
  })),
);

/** 当前选中的规则（用于展示模板与渠道提示） */
const selectedRule = computed<McsRuleDTO | undefined>(() => {
  if (editForm.mcsRuleId === undefined) {
    return undefined;
  }
  return rules.value.find((item) => item.id === editForm.mcsRuleId);
});

/** Select 远程搜索过滤：兼容 ant-design-vue 的 option 类型 */
function filterOption(input: string, option: undefined | { label?: unknown }) {
  return String(option?.label ?? '')
    .toLowerCase()
    .includes(input.toLowerCase());
}

/** 是否为直发模式（未选规则）：仅站内信，标题/正文必填 */
const isDirectSend = computed(() => editForm.mcsRuleId === undefined);

/** 收件人候选（拉前 100 条，可按姓名/用户名过滤） */
const userLoading = ref(false);
const userOptions = ref<{ label: string; value: number }[]>([]);

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => {
  const rules: Record<string, RuleObject | RuleObject[]> = {
    userId: [{ required: true, message: '请选择收件人', trigger: 'change' }],
  };
  // 直发模式：标题/正文必填；按规则发送可由后端用规则模板 + params 渲染
  if (isDirectSend.value) {
    rules.title = [{ required: true, message: '直发消息请输入标题', trigger: 'blur' }];
    rules.content = [{ required: true, message: '直发消息请输入正文', trigger: 'blur' }];
  }
  return rules;
});

function resetForm() {
  editForm.id = undefined;
  editForm.mcsRuleId = undefined;
  editForm.userId = undefined;
  editForm.title = '';
  editForm.content = '';
  editForm.paramsText = '';
  editForm.bizType = undefined;
  editForm.bizNo = undefined;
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
      const detail = await getMcsMsgDetailApi(id as number);
      editForm.id = detail.id;
      editForm.mcsRuleId = detail.mcsRuleId;
      editForm.userId = detail.userId;
      editForm.title = detail.title ?? '';
      editForm.content = detail.content ?? '';
      editForm.bizType = detail.bizType;
      editForm.bizNo = detail.bizNo;
      const params = detail.params;
      if (params && typeof params === 'object' && Object.keys(params).length > 0) {
        try {
          editForm.paramsText = JSON.stringify(params, null, 2);
        } catch {
          editForm.paramsText = String(params);
        }
      } else {
        editForm.paramsText = '';
      }
    } catch {
      message.error('消息详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 解析渲染参数 JSON 文本
 * @returns 解析失败时返回 null 并提示错误，空文本返回 undefined
 */
function parseParams(): null | Record<string, unknown> | undefined {
  const raw = trimText(editForm.paramsText);
  if (!raw) {
    return undefined;
  }
  try {
    const parsed = JSON.parse(raw);
    if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
      message.warning('渲染参数需为 JSON 对象（键值对），如 {"username": "Alice"}');
      return null;
    }
    return parsed as Record<string, unknown>;
  } catch {
    message.warning('渲染参数 JSON 解析失败，请检查格式（如 {"username": "Alice"}）');
    return null;
  }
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
  // 直发模式额外校验已在 editRules 中处理；渲染参数 JSON 校验
  const params = parseParams();
  if (params === null) {
    return false;
  }
  saving.value = true;
  try {
    const paramsPayload: McsMsgUpsertParams = {
      userId: editForm.userId,
      ...(editForm.mcsRuleId !== undefined ? { mcsRuleId: editForm.mcsRuleId } : {}),
      ...(trimText(editForm.title) ? { title: trimText(editForm.title) } : {}),
      ...(trimText(editForm.content) ? { content: trimText(editForm.content) } : {}),
      ...(params ? { params } : {}),
      ...(trimText(editForm.bizType) ? { bizType: trimText(editForm.bizType) } : {}),
      ...(trimText(editForm.bizNo) ? { bizNo: trimText(editForm.bizNo) } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertMcsMsgApi(paramsPayload);
    message.success(isEdit.value ? '修改成功' : '发送成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });

/** 加载收件人候选（拉前 100 条，失败不阻塞表单） */
async function loadUsers() {
  userLoading.value = true;
  try {
    const res = await getAccountPageApi({ page: 1, pageSize: 100 });
    userOptions.value = (res.records ?? []).map((item: AccountDTO) => ({
      label: `${item.nickName || item.accountName}（${item.accountName}）`,
      value: item.id,
    }));
  } catch {
    userOptions.value = [];
  } finally {
    userLoading.value = false;
  }
}

onMounted(() => {
  /** 规则候选（含 title/templateContent，用于展示模板提示；失败不阻塞） */
  getMcsRuleListApi({ limitSize: 300 })
    .then((list: McsRuleDTO[]) => {
      rules.value = list ?? [];
    })
    .catch(() => {
      rules.value = [];
    });
  loadUsers();
});
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="消息发送说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>选择消息规则：按规则渲染标题/正文（支持 ${param} 占位）并多渠道投递（短信 / 站内信）。</li>
          <li>不选规则（直发）：仅投递站内信，标题与正文必填，渲染参数不生效。</li>
          <li>渲染参数为 JSON 对象（如 {"username": "Alice", "orderNo": "X123"}），按规则发送时用于模板占位符替换。</li>
          <li>修改消息：仅修正内容快照与业务字段，不重新触发投递；后端审计字段由登录上下文注入。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="消息规则" name="mcsRuleId">
        <Select
          v-model:value="editForm.mcsRuleId"
          allow-clear
          show-search
          placeholder="选择消息规则（留空表示直发）"
          :options="ruleOptions"
          :filter-option="filterOption"
        />
        <template v-if="selectedRule" #extra>
          <div class="text-xs text-text-tertiary">
            <div>规则编码：{{ selectedRule.code || '-' }}</div>
            <div v-if="selectedRule.title">标题模板：{{ selectedRule.title }}</div>
            <div v-if="selectedRule.templateContent" class="break-all">
              正文模板：{{ selectedRule.templateContent }}
            </div>
            <div v-if="selectedRule.items?.length">
              投递渠道：{{
                selectedRule.items
                  .filter((it) => it.status === 'ENABLE')
                  .map((it) => it.pushType)
                  .join('、') || '无启用渠道'
              }}
            </div>
          </div>
        </template>
        <template v-else #extra>
          <div class="text-xs text-text-tertiary">
            未选规则即直发：仅投递站内信，标题/正文必填。
          </div>
        </template>
      </Form.Item>
      <Form.Item label="收件人" name="userId">
        <Select
          v-model:value="editForm.userId"
          show-search
          :loading="userLoading"
          placeholder="选择收件人"
          :options="userOptions"
          :filter-option="filterOption"
        />
      </Form.Item>
      <Form.Item label="标题" name="title">
        <Input
          v-model:value="editForm.title"
          placeholder="直发必填；按规则发送留空则用规则标题模板渲染"
        />
      </Form.Item>
      <Form.Item label="正文" name="content">
        <Input.TextArea
          v-model:value="editForm.content"
          :auto-size="{ minRows: 4, maxRows: 8 }"
          placeholder="直发必填；按规则发送留空则用规则正文模板渲染"
        />
      </Form.Item>
      <Form.Item v-if="!isDirectSend" label="渲染参数" name="paramsText">
        <Input.TextArea
          v-model:value="editForm.paramsText"
          :auto-size="{ minRows: 3, maxRows: 8 }"
          placeholder="JSON 对象，如 {&quot;username&quot;: &quot;Alice&quot;, &quot;orderNo&quot;: &quot;X123&quot;}"
        />
        <template #extra>
          <div class="text-xs text-text-tertiary">
            用于替换规则模板中的 ${param} 占位符，留空表示无渲染参数。
          </div>
        </template>
      </Form.Item>
      <Form.Item label="业务类型" name="bizType">
        <Input
          v-model:value="editForm.bizType"
          allow-clear
          placeholder="如 ANNOUNCE / ORDER / SYSTEM"
        />
      </Form.Item>
      <Form.Item label="业务单号" name="bizNo">
        <Input
          v-model:value="editForm.bizNo"
          allow-clear
          placeholder="同一业务可带同一 bizNo 用于幂等 / 追溯"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
