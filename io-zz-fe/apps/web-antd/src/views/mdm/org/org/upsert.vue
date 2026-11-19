<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  MdmOrgDTO,
  MdmOrgTreeNode,
  MdmOrgType,
  MdmOrgUpsertParams,
  MdmPostDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  Select,
  TreeSelect,
} from 'ant-design-vue';

import {
  getMdmOrgDetailApi,
  getMdmOrgStatusOptions,
  getMdmOrgTreeApi,
  getMdmOrgTypeOptions,
  getMdmPostListApi,
  upsertMdmOrgApi,
} from '#/api';

const props = defineProps<{ id?: number; presetParentId?: number }>();
const emit = defineEmits<{ success: [] }>();

const isEdit = computed(() => props.id !== undefined);
const saving = ref(false);
const formRef = ref<FormInstance>();
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const orgTree = ref<MdmOrgTreeNode[]>([]);
const posts = ref<MdmPostDTO[]>([]);

const form = reactive<{
  address?: string;
  code?: string;
  email?: string;
  leaderId?: number;
  mobile?: string;
  name?: string;
  orgType?: MdmOrgType;
  parentId?: number;
  postIds: number[];
  priority?: number;
  status?: 'DISABLE' | 'ENABLE';
}>({ name: undefined, orgType: 'DEPARTMENT', status: 'ENABLE', postIds: [] });

const rules: Record<string, RuleObject[]> = {
  name: [{ required: true, message: '请输入组织名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入组织编码', trigger: 'blur' }],
};

/** 收集自身及所有后代 ID：上级下拉需排除整棵子树，防止成环 */
function collectSubtreeIds(nodes: MdmOrgTreeNode[], targetId: number): Set<number> {
  const result = new Set<number>();
  const walk = (list: MdmOrgTreeNode[], inside: boolean) => {
    for (const node of list) {
      const hit = inside || node.id === targetId;
      if (hit) result.add(node.id);
      walk(node.children ?? [], hit);
    }
  };
  walk(nodes, false);
  return result;
}

const parentTreeData = computed(() => {
  const excluded = isEdit.value && props.id !== undefined
    ? collectSubtreeIds(orgTree.value, props.id)
    : new Set<number>();
  const convert = (nodes: MdmOrgTreeNode[]): any[] =>
    nodes
      .filter((node) => !excluded.has(node.id))
      .map((node) => ({
        title: node.name,
        value: node.id,
        disabled: node.status === 'DISABLE',
        children: convert(node.children ?? []),
      }));
  return convert(orgTree.value);
});

async function loadData() {
  const tasks: Promise<unknown>[] = [
    getMdmOrgTypeOptions(),
    getMdmOrgStatusOptions(),
    getMdmOrgTreeApi({ limitSize: 2000 }),
    getMdmPostListApi({ status: 'ENABLE' }),
  ];
  if (isEdit.value && props.id !== undefined) {
    tasks.push(getMdmOrgDetailApi(props.id, { needPosts: true }));
  }
  const [types, statuses, tree, postList, detail] = await Promise.all(tasks);
  typeOptions.value = types as WebOption[];
  statusOptions.value = statuses as WebOption[];
  orgTree.value = tree as MdmOrgTreeNode[];
  posts.value = postList as MdmPostDTO[];
  if (detail) {
    const org = detail as MdmOrgDTO;
    Object.assign(form, {
      code: org.code,
      name: org.name,
      orgType: org.orgType,
      parentId: org.parentId,
      priority: org.priority,
      mobile: org.mobile,
      email: org.email,
      address: org.address,
      leaderId: org.leaderId,
      status: org.status,
      postIds: (org.posts ?? []).map((item) => item.id),
    });
  } else if (props.presetParentId !== undefined) {
    form.parentId = props.presetParentId;
  }
}

async function submit() {
  await formRef.value?.validate();
  saving.value = true;
  try {
    const params: MdmOrgUpsertParams = {
      code: form.code?.trim(),
      name: form.name?.trim() ?? '',
      orgType: form.orgType,
      parentId: form.parentId ?? null,
      priority: form.priority,
      mobile: form.mobile?.trim(),
      email: form.email?.trim(),
      address: form.address?.trim(),
      leaderId: form.leaderId ?? null,
      status: form.status,
      postIds: form.postIds,
      updateNullFields: isEdit.value
        ? ['leaderId', 'mobile', 'email', 'address'].filter((field) => {
            const value = (form as Record<string, unknown>)[field];
            return value === undefined || value === null || value === '';
          })
        : undefined,
    };
    if (isEdit.value && props.id !== undefined) {
      params.id = props.id;
    }
    await upsertMdmOrgApi(params);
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
    <Form.Item label="组织编码" name="code" extra="创建后不可修改">
      <Input v-model:value="form.code" :disabled="isEdit" placeholder="请输入组织编码" />
    </Form.Item>
    <Form.Item label="组织名称" name="name">
      <Input v-model:value="form.name" placeholder="请输入组织名称" />
    </Form.Item>
    <Form.Item label="组织类型" name="orgType">
      <Select
        v-model:value="form.orgType"
        :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        placeholder="请选择组织类型"
      />
    </Form.Item>
    <Form.Item label="上级组织" name="parentId" extra="创建后不可修改">
      <TreeSelect
        v-model:value="form.parentId"
        :tree-data="parentTreeData"
        :disabled="isEdit"
        allow-clear
        tree-default-expand-all
        tree-node-filter-prop="title"
        show-search
        placeholder="不选表示顶级组织"
      />
    </Form.Item>
    <Form.Item label="组织岗位" name="postIds">
      <Select
        v-model:value="form.postIds"
        mode="multiple"
        allow-clear
        :options="posts.map((item) => ({ label: `${item.name}（${item.code ?? '-'}）`, value: item.id }))"
        placeholder="请选择组织下岗位"
      />
    </Form.Item>
    <Form.Item label="主管用户ID" name="leaderId">
      <InputNumber v-model:value="form.leaderId" class="w-full" :min="1" placeholder="仅保存用户 ID" />
    </Form.Item>
    <Form.Item label="排序" name="priority">
      <InputNumber v-model:value="form.priority" class="w-full" placeholder="请输入显示顺序" />
    </Form.Item>
    <Form.Item label="联系电话" name="mobile">
      <Input v-model:value="form.mobile" placeholder="请输入联系电话" />
    </Form.Item>
    <Form.Item label="邮箱" name="email">
      <Input v-model:value="form.email" placeholder="请输入邮箱" />
    </Form.Item>
    <Form.Item label="地址" name="address">
      <Input v-model:value="form.address" placeholder="请输入地址" />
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
