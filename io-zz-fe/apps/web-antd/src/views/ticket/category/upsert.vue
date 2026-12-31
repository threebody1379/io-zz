<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  TicketCategoryTreeNode,
  TicketCategoryUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getTicketCategoryDetailApi,
  getTicketCategoryStatusOptions,
  getTicketCategoryTreeApi,
  upsertTicketCategoryApi,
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
  code: undefined,
  id: undefined,
  name: '',
  parentId: undefined,
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

/** 上级分类树形下拉 */
const parentLoading = ref(false);
const parentTree = ref<TicketCategoryTreeNode[]>([]);

interface TreeSelectData {
  children?: TreeSelectData[];
  title: string;
  value: number;
}

/** 收集以 rootId 为根的子树全部节点 ID（含自身） */
function collectSubtreeIds(
  nodes: TicketCategoryTreeNode[],
  rootId: number,
  acc: Set<number>,
): boolean {
  for (const node of nodes) {
    if (node.id === rootId) {
      const stack = [node];
      while (stack.length > 0) {
        const current = stack.pop();
        if (!current) break;
        acc.add(current.id);
        stack.push(...(current.children ?? []));
      }
      return true;
    }
    if (collectSubtreeIds(node.children ?? [], rootId, acc)) return true;
  }
  return false;
}

/** 候选父分类：编辑时排除自身及后代，防止成环（后端同样做防环校验） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excluded = new Set<number>();
  if (isEdit.value && editForm.id !== undefined) {
    collectSubtreeIds(parentTree.value, editForm.id, excluded);
  }
  const toData = (nodes: TicketCategoryTreeNode[]): TreeSelectData[] =>
    nodes
      .filter((node) => !excluded.has(node.id))
      .map((node) => {
        const children = toData(node.children ?? []);
        return {
          children: children.length > 0 ? children : undefined,
          title: node.name,
          value: node.id,
        };
      });
  return toData(parentTree.value);
});

async function loadParentCategories() {
  parentLoading.value = true;
  try {
    parentTree.value = await getTicketCategoryTreeApi({ limitSize: 1000 });
  } finally {
    parentLoading.value = false;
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
    await loadParentCategories().catch(() => {});
    if (isEdit.value) {
      loading.value = true;
      try {
        const detail = await getTicketCategoryDetailApi(id as number);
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
    } else if (props.presetParentId !== undefined) {
      editForm.parentId = props.presetParentId;
    }
  },
  { immediate: true },
);

getTicketCategoryStatusOptions().then((options) => {
  statusOptions.value = options;
});

/** 提交新增/修改，由抽屉底栏按钮调用 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: TicketCategoryUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.parentId !== undefined) {
      params.parentId = editForm.parentId;
    }
    await upsertTicketCategoryApi(params);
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
          :loading="parentLoading"
          :not-found-content="parentLoading ? undefined : '未找到匹配的分类'"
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
          :min="0"
          class="w-full"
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
