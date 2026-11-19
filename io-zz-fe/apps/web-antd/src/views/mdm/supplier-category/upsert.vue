<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  SupplierCategoryTreeNode,
  SupplierCategoryUpsertParams,
  WebOption,
} from '#/api';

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
  getSupplierCategoryDetailApi,
  getSupplierCategoryStatusOptions,
  getSupplierCategoryTreeApi,
  upsertSupplierCategoryApi,
} from '#/api';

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

const statusOptions = ref<WebOption[]>([]);
const categoryTree = ref<SupplierCategoryTreeNode[]>([]);
const treeLoading = ref(false);

interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

function toTreeSelectData(nodes: SupplierCategoryTreeNode[]): TreeSelectData[] {
  return nodes.map((node) => {
    const children = toTreeSelectData(node.children ?? []);
    return {
      children: children.length > 0 ? children : undefined,
      disabled: node.status === 'DISABLE',
      title: node.name,
      value: node.id,
    };
  });
}

/** 上级分类候选（编辑时排除自身及子树，避免自引用） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excludeId = editForm.id;
  const filter = (
    nodes: SupplierCategoryTreeNode[],
  ): SupplierCategoryTreeNode[] =>
    nodes
      .filter((node) => node.id !== excludeId)
      .map((node) => ({ ...node, children: filter(node.children ?? []) }));
  return toTreeSelectData(filter(categoryTree.value));
});

async function loadCategoryTree() {
  treeLoading.value = true;
  try {
    categoryTree.value = await getSupplierCategoryTreeApi({ limitSize: 2000 });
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
    if (isEdit.value) {
      loading.value = true;
      try {
        const detail = await getSupplierCategoryDetailApi(id as number);
        editForm.id = detail.id;
        editForm.name = detail.name;
        editForm.code = detail.code || undefined;
        editForm.parentId = detail.parentId ?? undefined;
        editForm.priority = detail.priority ?? 0;
        editForm.status = detail.status ?? 'ENABLE';
      } catch {
        message.error('供应商分类详情加载失败');
      } finally {
        loading.value = false;
      }
    } else if (props.presetParentId !== undefined) {
      editForm.parentId = props.presetParentId;
    }
  },
  { immediate: true },
);

getSupplierCategoryStatusOptions().then((options) => {
  statusOptions.value = options;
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
    const params: SupplierCategoryUpsertParams = {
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
      // 上级分类仅新增可传（创建后不可修改）
      if (editForm.parentId !== undefined) {
        params.parentId = editForm.parentId;
      }
    }
    await upsertSupplierCategoryApi(params);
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
      message="供应商分类说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>分类编码创建后不可修改，留空由系统按 MD_SUPPLIER_CATEGORY 场景生成。</li>
          <li>上级分类创建后不可修改，需要调整层级请新增分类后搬迁数据。</li>
          <li>被启用供应商引用的分类禁止禁用；分类树只承载层级归属。</li>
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
          :not-found-content="treeLoading ? undefined : '未找到匹配的分类'"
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
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
