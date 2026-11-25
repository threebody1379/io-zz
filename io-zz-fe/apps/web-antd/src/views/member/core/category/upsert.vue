<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberCategoryTreeNode,
  MemberCategoryUpsertParams,
} from '#/api/member';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getMemberCategoryDetailApi,
  getMemberCategoryStatusOptions,
  getMemberCategoryTreeApi,
  upsertMemberCategoryApi,
} from '#/api/member';

const props = defineProps<{
  id?: number;
  /** 新增下级分类时预设的父分类 ID */
  presetParentId?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  code?: string;
  id?: number;
  name: string;
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
}>({
  name: '',
  code: undefined,
  parentId: undefined,
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<{ label: string; value: string }[]>([]);
const categoryTree = ref<MemberCategoryTreeNode[]>([]);
const treeLoading = ref(false);

interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

/** 上级候选：禁用节点不可选；编辑时排除自身子树（编辑态本身禁用上级选择） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excludeId = editForm.id;
  const filter = (nodes: MemberCategoryTreeNode[]): MemberCategoryTreeNode[] =>
    nodes
      .filter((node) => node.id !== excludeId)
      .map((node) => ({ ...node, children: filter(node.children ?? []) }));
  const convert = (nodes: MemberCategoryTreeNode[]): TreeSelectData[] =>
    nodes.map((node) => {
      const children = convert(node.children ?? []);
      return {
        children: children.length > 0 ? children : undefined,
        disabled: node.status === 'DISABLE',
        title: node.name,
        value: node.id,
      };
    });
  return convert(filter(categoryTree.value));
});

async function loadCategoryTree() {
  treeLoading.value = true;
  try {
    categoryTree.value = await getMemberCategoryTreeApi({ limitSize: 2000 });
  } catch {
    categoryTree.value = [];
  } finally {
    treeLoading.value = false;
  }
}

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.parentId = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    await loadCategoryTree();
    if (!isEdit.value) {
      if (props.presetParentId !== undefined) {
        editForm.parentId = props.presetParentId;
      }
      return;
    }
    loading.value = true;
    try {
      const detail = await getMemberCategoryDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.parentId = detail.parentId ?? undefined;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('分类详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberCategoryStatusOptions().then((options) => {
  statusOptions.value = options.map((item) => ({ label: item.name, value: item.code }));
});

/** 由抽屉底栏调用 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: MemberCategoryUpsertParams = {
      name: editForm.name.trim(),
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else {
      if (editForm.code?.trim()) {
        params.code = editForm.code.trim();
      }
      if (editForm.parentId !== undefined) {
        params.parentId = editForm.parentId;
      }
    }
    await upsertMemberCategoryApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="会员分类说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>分类编码创建后不可修改，留空由系统生成。</li>
          <li>上级分类创建后不可修改，需要调整层级请新增分类后搬迁会员。</li>
          <li>存在启用的会员引用或启用子分类时不能禁用该分类。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="分类名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入分类名称" />
      </Form.Item>
      <Form.Item label="分类编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="上级分类" name="parentId">
        <TreeSelect
          v-model:value="editForm.parentId"
          allow-clear
          :disabled="isEdit"
          :loading="treeLoading"
          :tree-data="parentTreeData"
          placeholder="不选择则为顶级分类"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          class="w-full"
          :min="0"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select v-model:value="editForm.status" :options="statusOptions" />
      </Form.Item>
    </Form>
  </Spin>
</template>
