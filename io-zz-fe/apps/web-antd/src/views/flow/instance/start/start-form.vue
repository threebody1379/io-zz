<script setup lang="ts">
/**
 * 发起流程抽屉内容：申请标题 + 模板关联表单（动态渲染）
 * @description 由发起流程页抽屉挂载；表单条目按模板 formId 加载（/form/detail），
 * 提交时标题 + 表单值一并提交（formData 按字段编码为键，后端同步作为流程变量）。
 */
import type { FormItem, TemplateDTO } from '#/api';

import { ref, watch } from 'vue';

import { Form, Input, message, Spin } from 'ant-design-vue';

import { getFormDetailApi, startInstanceApi } from '#/api';

import FlowForm from '../components/flow-form.vue';

const props = defineProps<{
  /** 待发起的流程模板（undefined 表示未选择） */
  template?: null | TemplateDTO;
}>();

const emit = defineEmits<{
  /** 提交成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 页面加载/提交中标记 */
const loading = ref(false);
const saving = ref(false);

/** 申请标题（默认取流程名称，可修改） */
const title = ref('');

/** 表单条目（模板未关联表单时为空，仅提交标题） */
const formItems = ref<FormItem[]>([]);

/** 动态表单实例：抽屉底栏按钮通过它校验与取值 */
const formRef = ref<InstanceType<typeof FlowForm>>();

watch(
  () => props.template,
  async (template) => {
    formItems.value = [];
    title.value = template?.name ?? '';
    if (!template?.formId) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getFormDetailApi(template.formId);
      formItems.value = detail.items ?? [];
    } catch {
      message.error('表单加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 提交发起（由抽屉底栏按钮调用）
 * @returns 是否提交成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  if (!props.template) {
    return false;
  }
  if (!title.value.trim()) {
    message.error('请输入申请标题');
    return false;
  }
  const valid = await formRef.value?.validate();
  if (!valid) {
    return false;
  }
  saving.value = true;
  try {
    await startInstanceApi({
      templateId: props.template.id,
      title: title.value.trim(),
      formData: formRef.value?.getValues() ?? {},
    });
    message.success('提交成功');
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
    <div v-if="template" class="flex flex-col gap-4">
      <Form :label-col="{ span: 4 }" :wrapper-col="{ span: 20 }">
        <Form.Item label="申请标题" required>
          <Input
            v-model:value="title"
            allow-clear
            placeholder="请输入申请标题"
          />
        </Form.Item>
        <Form.Item label="所属流程">
          <span class="text-sm">{{ template.name }}</span>
        </Form.Item>
      </Form>

      <!-- 动态表单：模板未关联表单时提示仅提交标题 -->
      <FlowForm v-if="formItems.length > 0" ref="formRef" :items="formItems" />
      <div v-else class="text-sm text-muted-foreground">
        该流程未关联表单，将仅按标题提交
      </div>
    </div>
  </Spin>
</template>
