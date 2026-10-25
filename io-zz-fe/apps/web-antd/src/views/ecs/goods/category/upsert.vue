<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GoodsCategoryTreeNode,
  GoodsCategoryUpsertParams,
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
  getGoodsCategoryDetailApi,
  getGoodsCategoryStatusOptions,
  getGoodsCategoryTreeApi,
  upsertGoodsCategoryApi,
} from '#/api';

/** 编辑时的分类 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
  /** 新增下级分类时预设的父分类 ID（新增顶级分类时不传） */
  presetParentId?: number;
}>();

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
  icon?: string;
  id?: number;
  name: string;
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
}>({
  name: '',
  code: undefined,
  icon: undefined,
  parentId: undefined,
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 状态下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);

/** ---------- 上级分类（/tree 树形下拉，编辑时排除自身及后代防环） ---------- */
const parentLoading = ref(false);
const parentTree = ref<GoodsCategoryTreeNode[]>([]);

/** 树形下拉数据结构 */
interface TreeSelectData {
  children?: TreeSelectData[];
  title: string;
  value: number;
}

/** 收集以 rootId 为根的子树的全部节点 ID（含自身） */
function collectSubtreeIds(
  nodes: GoodsCategoryTreeNode[],
  rootId: number,
  acc: Set<number>,
): boolean {
  for (const node of nodes) {
    if (node.id === rootId) {
      const stack = [node];
      while (stack.length > 0) {
        const current = stack.pop();
        if (!current) {
          break;
        }
        acc.add(current.id);
        stack.push(...(current.children ?? []));
      }
      return true;
    }
    if (collectSubtreeIds(node.children ?? [], rootId, acc)) {
      return true;
    }
  }
  return false;
}

/** 候选父分类（编辑时过滤掉自身 + 后代，防止成环；与后端防环校验一致） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excluded = new Set<number>();
  if (isEdit.value && editForm.id !== undefined) {
    collectSubtreeIds(parentTree.value, editForm.id, excluded);
  }
  const toData = (nodes: GoodsCategoryTreeNode[]): TreeSelectData[] =>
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

/** 加载全量分类树（父分类下拉候选） */
async function loadParentCategories() {
  parentLoading.value = true;
  try {
    parentTree.value = await getGoodsCategoryTreeApi({ limitSize: 1000 });
  } finally {
    parentLoading.value = false;
  }
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.icon = undefined;
  editForm.parentId = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 加载父分类候选数据（失败不影响主流程，表单仍可填写）
    await loadParentCategories().catch(() => {});
    if (isEdit.value) {
      // 编辑：拉详情回填基本信息
      loading.value = true;
      try {
        const detail = await getGoodsCategoryDetailApi(id as number);
        editForm.id = detail.id;
        editForm.name = detail.name;
        editForm.code = detail.code || undefined;
        editForm.icon = detail.icon || undefined;
        editForm.parentId = detail.parentId ?? undefined;
        editForm.priority = detail.priority ?? 0;
        editForm.status = detail.status ?? 'ENABLE';
      } catch {
        message.error('分类详情加载失败');
      } finally {
        loading.value = false;
      }
    } else if (props.presetParentId !== undefined) {
      // 新增下级分类：预设父分类
      editForm.parentId = props.presetParentId;
    }
  },
  { immediate: true },
);

getGoodsCategoryStatusOptions().then((options) => {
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
    const params: GoodsCategoryUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code;
    }
    // 上级分类：有值传值，无值不传（顶级分类）
    if (editForm.parentId !== undefined) {
      params.parentId = editForm.parentId;
    }
    // 图标：有值才传，避免空字符串触发后端校验
    if (editForm.icon) {
      params.icon = editForm.icon;
    }
    await upsertGoodsCategoryApi(params);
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
        <!-- 分类编码为业务标识，编辑模式不允许修改（同表单/角色约定） -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="上级分类" name="parentId">
        <!-- 编辑时允许变更上级：候选已排除自身及后代，后端同样做防环校验 -->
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
      <Form.Item label="图标" name="icon">
        <Input v-model:value="editForm.icon" placeholder="请输入分类图标URL" />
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
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
