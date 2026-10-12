<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { SmsTemplateDTO } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Spin } from 'ant-design-vue';

import { sendSmsSyncApi } from '#/api';

const props = defineProps<{
  /** 待测试发送的模板（提供 code 与内容用于解析变量） */
  template?: SmsTemplateDTO;
}>();

const emit = defineEmits<{
  /** 发送成功 */
  success: [];
}>();

const saving = ref(false);
const formRef = ref();

const trimText = (value?: string) => value?.trim() || undefined;

/** 从模板内容解析变量占位符（如 ${name} / ${user.code}），去重保序 */
const vars = computed<string[]>(() => {
  const content = props.template?.content ?? '';
  const seen = new Set<string>();
  const list: string[] = [];
  const reg = /\$\{\s*([\w.]+)\s*\}/g;
  let match: null | RegExpExecArray;
  while ((match = reg.exec(content)) !== null) {
    const name = match[1] ?? '';
    if (!seen.has(name)) {
      seen.add(name);
      list.push(name);
    }
  }
  return list;
});

const form = reactive<{
  mobiles: string;
  params: Record<string, string>;
}>({
  mobiles: '',
  params: {},
});

/** 切换模板时按变量重置输入项，并清空手机号 */
watch(
  () => props.template,
  () => {
    const params: Record<string, string> = {};
    vars.value.forEach((key) => {
      params[key] = form.params[key] ?? '';
    });
    form.params = params;
    form.mobiles = '';
  },
  { immediate: true },
);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  mobiles: [
    { required: true, message: '请输入测试手机号', trigger: 'blur' },
    {
      pattern: /^[\d\s,，;；]+$/,
      message: '手机号仅可包含数字与分隔符（逗号/分号/空格）',
      trigger: 'blur',
    },
  ],
};

/** 解析手机号（支持逗号/分号/空格/换行分隔） */
function parseMobiles(raw: string): string[] {
  return raw
    .split(/[\s,，;；]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

/**
 * 发送测试短信
 * @returns 是否发送成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  const mobiles = parseMobiles(form.mobiles);
  if (mobiles.length === 0) {
    message.error('请输入至少一个测试手机号');
    return false;
  }
  const params: Record<string, unknown> = {};
  vars.value.forEach((key) => {
    const value = trimText(form.params[key]);
    if (value) {
      params[key] = value;
    }
  });
  saving.value = true;
  try {
    await sendSmsSyncApi({
      code: props.template?.code ?? '',
      mobiles,
      params,
    });
    message.success('测试短信同步发送成功');
    emit('success');
    return true;
  } catch {
    return false;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="saving">
    <!-- 功能说明 -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="测试发送说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>测试短信按模板内容同步发送：填写接收手机号与变量值，点击「发送」即调用同步发送接口，接口返回即发送完成。</li>
          <li>变量由模板内容中的占位符（如 ${name}）自动解析，留空则对应变量不传。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="formRef"
      :label-col="{ span: 6 }"
      :model="form"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="模板编码">
        <span class="break-all text-sm">{{ template?.code || '-' }}</span>
      </Form.Item>
      <Form.Item label="模板内容">
        <div class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">
          {{ template?.content || '-' }}
        </div>
      </Form.Item>
      <Form.Item label="测试手机号" name="mobiles">
        <Input.TextArea
          v-model:value="form.mobiles"
          :rows="3"
          placeholder="多个手机号用逗号/空格分隔，最多 100 个"
        />
      </Form.Item>
      <template v-if="vars.length">
        <Form.Item v-for="key in vars" :key="key" :label="`变量 ${key}`">
          <Input v-model:value="form.params[key]" :placeholder="`请输入 ${key} 的值`" />
        </Form.Item>
      </template>
      <div v-else class="mb-4 text-xs text-muted-foreground">该模板内容未包含变量占位符。</div>
    </Form>
  </Spin>
</template>
