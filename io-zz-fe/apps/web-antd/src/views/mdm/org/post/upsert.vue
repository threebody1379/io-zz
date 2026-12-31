<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, MdmPostDTO, MdmPostUpsertParams, WebOption } from '#/api';
import type { CategoryTreeNode } from '#/api/foundation';

import { computed, onMounted, reactive, ref } from 'vue';

import { Form, Input, InputNumber, Select, TreeSelect } from 'ant-design-vue';

import {
  getMdmPostDetailApi,
  getMdmPostStatusOptions,
  upsertMdmPostApi,
} from '#/api';
import { getCategoryTreeApi } from '#/api/foundation';

const props = defineProps<{ id?: number; presetCategoryId?: number }>();
const emit = defineEmits<{ success: [] }>();

const isEdit = computed(() => props.id !== undefined);
const saving = ref(false);
const formRef = ref<FormInstance>();
const statusOptions = ref<WebOption[]>([]);
const categoryTree = ref<CategoryTreeNode[]>([]);

const form = reactive<{
  categoryId?: number;
  code?: string;
  name?: string;
  priority?: number;
  status?: EnableStatus;
}>({ name: undefined, status: 'ENABLE' });

const rules: Record<string, RuleObject[]> = {
  name: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入岗位编码', trigger: 'blur' }],
};

function toTreeData(nodes: CategoryTreeNode[]): any[] {
  return nodes.map((node) => ({
    title: node.code ? `${node.name}（${node.code}）` : node.name,
    value: node.id,
    disabled: node.status === 'DISABLE',
    children: toTreeData(node.children ?? []),
  }));
}

async function loadData() {
  const tasks: Promise<unknown>[] = [
    getMdmPostStatusOptions(),
    getCategoryTreeApi({ type: 'POST', limitSize: 2000 }),
  ];
  if (isEdit.value && props.id !== undefined) {
    tasks.push(getMdmPostDetailApi(props.id, { needCategory: true }));
  }
  const [statuses, tree, detail] = await Promise.all(tasks);
  statusOptions.value = statuses as WebOption[];
  categoryTree.value = tree as CategoryTreeNode[];
  if (detail) {
    const post = detail as MdmPostDTO;
    Object.assign(form, {
      code: post.code,
      name: post.name,
      categoryId: post.categoryId,
      priority: post.priority,
      status: post.status,
    });
  } else if (props.presetCategoryId !== undefined) {
    form.categoryId = props.presetCategoryId;
  }
}

async function submit() {
  await formRef.value?.validate();
  saving.value = true;
  try {
    const params: MdmPostUpsertParams = {
      code: form.code?.trim(),
      name: form.name?.trim() ?? '',
      categoryId: form.categoryId ?? null,
      priority: form.priority,
      status: form.status,
      updateNullFields:
        isEdit.value && form.categoryId === undefined ? ['categoryId'] : undefined,
    };
    if (isEdit.value && props.id !== undefined) {
      params.id = props.id;
    }
    await upsertMdmPostApi(params);
    emit('success');
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
onMounted(loadData);
</script>

<template>
  <Form ref="formRef" :model="form" :rules="rules" :label-col="{ span: 5 }" :wrapper-col="{ span: 19 }">
    <Form.Item label="岗位编码" name="code" extra="创建后不可修改">
      <Input v-model:value="form.code" :disabled="isEdit" placeholder="请输入岗位编码" />
    </Form.Item>
    <Form.Item label="岗位名称" name="name">
      <Input v-model:value="form.name" placeholder="请输入岗位名称" />
    </Form.Item>
    <Form.Item label="岗位分类" name="categoryId">
      <TreeSelect
        v-model:value="form.categoryId"
        :tree-data="toTreeData(categoryTree)"
        allow-clear
        tree-default-expand-all
        tree-node-filter-prop="title"
        show-search
        placeholder="请选择岗位分类"
      />
    </Form.Item>
    <Form.Item label="排序" name="priority">
      <InputNumber v-model:value="form.priority" class="w-full" placeholder="请输入显示顺序" />
    </Form.Item>
    <Form.Item label="状态" name="status">
      <Select
        v-model:value="form.status"
        :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        placeholder="请选择状态"
      />
    </Form.Item>
  </Form>
</template>
