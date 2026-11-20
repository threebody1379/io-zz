<script setup lang="ts">
/**
 * 发起流程抽屉内容：申请标题 + 模板关联表单（动态渲染）+ 发起人自选审批人
 * @description 由发起流程页抽屉挂载；表单条目按模板 formId 加载（/form/detail），
 * 提交时标题 + 表单值一并提交（formData 按字段编码为键，后端同步作为流程变量）。
 * 「发起人自选」节点编译为变量表达式 rootSelect_<节点id>，本页负责选人并写入同名 formData。
 */
import type { FormItem, TemplateDTO } from '#/api';
import type { SimpleFlowNode } from '#/views/flow/template/template/design/simple/model';

import { reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getFormDetailApi, getAccountListApi, startInstanceApi } from '#/api';
import { parseSimpleModel } from '#/views/flow/template/template/design/simple/compiler';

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

/** 发起人自选节点 */
interface RootSelectItem {
  /** 节点 id（流程变量 rootSelect_<id>） */
  id: string;
  /** 是否多选 */
  multiple: boolean;
  /** 节点名称 */
  name: string;
}

const rootSelectItems = ref<RootSelectItem[]>([]);
/** 节点 → 已选用户（单选为数字，多选为数组） */
const rootSelectValues = reactive<
  Record<string, number | number[] | undefined>
>({});
/** 自选审批人候选（本地搜索） */
const userOptions = ref<{ label: string; value: number }[]>([]);

/** 动态表单实例：抽屉底栏按钮通过它校验与取值 */
const formRef = ref<InstanceType<typeof FlowForm>>();

/** 从模型里收集「发起人自选」节点（含分支递归） */
function collectRootSelect(nodes: SimpleFlowNode[]): RootSelectItem[] {
  const result: RootSelectItem[] = [];
  const walk = (list: SimpleFlowNode[]) => {
    list.forEach((node) => {
      if (node.type === 'approval' && node.rootSelect) {
        result.push({
          id: node.id,
          multiple: node.rootSelect.multiple,
          name: node.name,
        });
      }
      node.branches?.forEach((branch) => walk(branch.nodes));
    });
  };
  walk(nodes);
  return result;
}

/** 节点已选用户 → id 数组 */
function selectedIds(nodeId: string): number[] {
  const value = rootSelectValues[nodeId];
  if (Array.isArray(value)) {
    return value;
  }
  return value === undefined ? [] : [value];
}

/** 加载模板关联表单 */
async function loadForm(formId: number): Promise<void> {
  const detail = await getFormDetailApi(formId).catch(() => null);
  if (!detail) {
    message.error('表单加载失败');
    return;
  }
  formItems.value = detail.items ?? [];
}

/** 加载自选审批人候选 */
async function loadUsers(): Promise<void> {
  const users = await getAccountListApi({}).catch(() => []);
  userOptions.value = users.map((user) => ({
    label: user.nickName || user.accountName,
    value: user.id,
  }));
}

watch(
  () => props.template,
  async (template) => {
    formItems.value = [];
    rootSelectItems.value = [];
    Object.keys(rootSelectValues).forEach((key) => {
      delete rootSelectValues[key];
    });
    title.value = template?.name ?? '';
    if (!template) {
      return;
    }
    // 发起人自选：从模板内嵌模型还原需发起时选人的节点
    rootSelectItems.value = collectRootSelect(
      parseSimpleModel(template.bpmnXml)?.nodes ?? [],
    );
    loading.value = true;
    try {
      await Promise.all([
        template.formId ? loadForm(template.formId) : Promise.resolve(),
        rootSelectItems.value.length > 0 ? loadUsers() : Promise.resolve(),
      ]);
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
  // 发起人自选：写入 rootSelect_<节点id> 流程变量（单选存单个ID，多选存逗号分隔ID）
  const formData: Record<string, unknown> = {
    ...(formRef.value?.getValues() ?? {}),
  };
  for (const item of rootSelectItems.value) {
    const ids = selectedIds(item.id);
    if (ids.length === 0) {
      message.error(`请选择「${item.name}」的审批人`);
      return false;
    }
    formData[`rootSelect_${item.id}`] = item.multiple
      ? ids.join(',')
      : String(ids[0]);
  }
  saving.value = true;
  try {
    await startInstanceApi({
      formData,
      templateId: props.template.id,
      title: title.value.trim(),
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
        <!-- 发起人自选审批人：每个节点一条，单选/多选按模板配置 -->
        <Form.Item
          v-for="item of rootSelectItems"
          :key="item.id"
          :label="item.name"
          required
        >
          <Select
            v-model:value="rootSelectValues[item.id]"
            :mode="item.multiple ? 'multiple' : undefined"
            :options="userOptions"
            :placeholder="`请选择「${item.name}」的审批人`"
            allow-clear
            option-filter-prop="label"
            show-search
          />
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
