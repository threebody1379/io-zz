<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WebOption } from '#/api';
import type {
  CategoryTreeNode,
  CategoryType,
  CategoryUpsertParams,
} from '#/api/foundation';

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
  getCategoryDetailApi,
  getCategoryStatusOptions,
  getCategoryTreeApi,
  getCategoryTypeOptions,
  upsertCategoryApi,
} from '#/api/foundation';

/** 编辑时的分类 ID，不传或为空表示新增 */
const props = withDefaults(
  defineProps<{
    id?: number;
    /** 分类域（新增时按此域创建；通用分类按 type 隔离） */
    type?: CategoryType;
    /** 新增下级分类时预设的父分类 ID（新增顶级分类时不传） */
    presetParentId?: number;
  }>(),
  { type: 'MATERIAL' },
);

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填/保存中标记 */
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

/** 分类域选项（仅用于提示，新增域由外部 prop 决定） */
const typeOptions = ref<WebOption[]>([]);
/** 状态下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);
/** 分类树（上级分类候选） */
const categoryTree = ref<CategoryTreeNode[]>([]);
const treeLoading = ref(false);

/** 当前分类域文本 */
const typeLabel = computed(
  () => typeOptions.value.find((item) => item.code === props.type)?.name ?? props.type,
);

/** 树形下拉数据结构 */
interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

/** 分类树 → TreeSelect 数据结构（禁用分类不可选，避免后端拒绝） */
function toTreeSelectData(nodes: CategoryTreeNode[]): TreeSelectData[] {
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

/** 上级分类候选（全量分类树；编辑时排除自身及其子树，避免自引用） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excludeId = editForm.id;
  const filter = (
    nodes: CategoryTreeNode[],
  ): CategoryTreeNode[] => {
    return nodes
      .filter((node) => node.id !== excludeId)
      .map((node) => ({ ...node, children: filter(node.children ?? []) }));
  };
  return toTreeSelectData(filter(categoryTree.value));
});

/** 加载分类树（上级分类候选，按当前分类域） */
async function loadCategoryTree() {
  treeLoading.value = true;
  try {
    categoryTree.value = await getCategoryTreeApi({
      type: props.type,
      limitSize: 2000,
    });
  } catch {
    categoryTree.value = [];
  } finally {
    treeLoading.value = false;
  }
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.parentId = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
}

watch(
  () => [props.id, props.type] as const,
  async ([id, type]) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    await loadCategoryTree();
    if (isEdit.value) {
      loading.value = true;
      try {
        const detail = await getCategoryDetailApi(id as number, { type });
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

getCategoryTypeOptions().then((options) => {
  typeOptions.value = options;
});
getCategoryStatusOptions().then((options) => {
  statusOptions.value = options;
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
  saving.value = true;
  try {
    const params: CategoryUpsertParams = {
      name: editForm.name.trim(),
      type: props.type,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else {
      if (editForm.code?.trim()) {
        // 编码：仅新增且用户填写时透传（后端亦会自动生成）
        params.code = editForm.code.trim();
      }
      // 上级分类：仅新增可传（创建后不可修改）
      if (editForm.parentId !== undefined) {
        params.parentId = editForm.parentId;
      }
    }
    await upsertCategoryApi(params);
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
      :message="`${typeLabel}说明`"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>分类编码创建后不可修改，留空由系统按对应域场景生成。</li>
          <li>上级分类创建后不可修改，需要调整层级请新增分类后搬迁数据。</li>
          <li>分类只做分类管理，不绑定扩展属性；属性定义按域对全部主档全局可用。</li>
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
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </Form>

  </Spin>
</template>
