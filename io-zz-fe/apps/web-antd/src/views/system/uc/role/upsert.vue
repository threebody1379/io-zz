<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  RoleTreeNode,
  RoleUpsertParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Spin,
  Switch,
  TreeSelect,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getRoleDetailApi,
  getRoleTreeApi,
  upsertRoleApi,
} from '#/api';

/** 编辑时的角色 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
  /** 新增下级角色时预设的父角色 ID（新增顶级时不传） */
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
/** 编辑加载详情时的原始「超级管理员」状态（用于计算特性差异） */
const origSuperAdmin = ref(false);

/** 角色基础信息表单（不含数据权限/菜单权限，权限在独立页面维护） */
const editFormRef = ref();
const editForm = reactive<{
  code?: string;
  id?: number;
  name: string;
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
  superAdmin: boolean;
}>({
  name: '',
  code: undefined,
  parentId: undefined,
  priority: 1,
  status: 'ENABLE',
  superAdmin: false,
});

/** 状态下拉选项（role web-options 与 EnableEnum 一致，直接内置） */
const STATUS_OPTIONS = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** ---------- 上级角色（/role/tree 树形下拉，排除自身及后代防环） ---------- */
const parentLoading = ref(false);
const parentTree = ref<RoleTreeNode[]>([]);

/** 树形下拉数据结构 */
interface TreeSelectData {
  children?: TreeSelectData[];
  title: string;
  value: number;
}

/** 收集以 rootId 为根的子树的全部节点 ID（含自身） */
function collectSubtreeIds(
  nodes: RoleTreeNode[],
  rootId: number,
  acc: Set<number>,
): boolean {
  for (const node of nodes) {
    if (node.id === rootId) {
      const stack = [node];
      while (stack.length) {
        const current = stack.pop()!;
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

/** 候选父角色（编辑时过滤掉自身 + 后代，防止环） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excluded = new Set<number>();
  if (isEdit.value && editForm.id !== undefined) {
    collectSubtreeIds(parentTree.value, editForm.id, excluded);
  }
  const toData = (nodes: RoleTreeNode[]): TreeSelectData[] =>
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

/** 加载全量角色树（父角色下拉候选） */
async function loadParentRoles() {
  parentLoading.value = true;
  try {
    parentTree.value = await getRoleTreeApi({ limitSize: 1000 });
  } finally {
    parentLoading.value = false;
  }
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.parentId = undefined;
  editForm.priority = 1;
  editForm.status = 'ENABLE';
  editForm.superAdmin = false;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    origSuperAdmin.value = false;
    // 加载父角色候选数据（失败不影响主流程，表单仍可填写）
    await loadParentRoles().catch(() => {});
    if (isEdit.value) {
      // 编辑：拉详情回填基本信息
      loading.value = true;
      try {
        const detail = await getRoleDetailApi(id as number);
        editForm.id = detail.id;
        editForm.name = detail.name;
        editForm.code = detail.code || undefined;
        editForm.parentId = detail.parentId ?? undefined;
        editForm.priority = detail.priority ?? 1;
        editForm.status = detail.status ?? 'ENABLE';
        editForm.superAdmin = detail.features?.includes('SUPER_ADMIN') ?? false;
        origSuperAdmin.value = editForm.superAdmin;
      } catch {
        message.error('角色详情加载失败');
      } finally {
        loading.value = false;
      }
    } else if (props.presetParentId !== undefined) {
      // 新增下级角色：预设父角色
      editForm.parentId = props.presetParentId;
    }
  },
  { immediate: true },
);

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
    const params: RoleUpsertParams = {
      name: editForm.name,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else {
      // 新增角色默认所有数据范围，后续可在「数据权限」页单独调整
      params.dataScope = 'ALL';
    }
    if (editForm.parentId !== undefined) {
      params.parentId = editForm.parentId;
    }
    if (editForm.priority !== undefined) {
      params.priority = editForm.priority;
    }
    params.status = editForm.status ?? 'ENABLE';
    // 空字符串会触发后端参数校验失败，仅传有值字段
    if (editForm.code) {
      params.code = editForm.code;
    }
    // 超级管理员特性：仅显式变化时传差异集合（后端基于现有位叠加/移除）
    if (isEdit.value) {
      const enabledFeatures: string[] = [];
      const disabledFeatures: string[] = [];
      if (editForm.superAdmin && !origSuperAdmin.value) {
        enabledFeatures.push('SUPER_ADMIN');
      }
      if (!editForm.superAdmin && origSuperAdmin.value) {
        disabledFeatures.push('SUPER_ADMIN');
      }
      if (enabledFeatures.length) {
        params.enabledFeatures = enabledFeatures;
      }
      if (disabledFeatures.length) {
        params.disabledFeatures = disabledFeatures;
      }
    }
    await upsertRoleApi(params);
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
      <Form.Item label="角色名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入角色名称" />
      </Form.Item>
      <Form.Item label="角色编码" name="code">
        <!-- 角色编码为业务标识，编辑模式不允许修改（同客户端/部门约定） -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="请输入角色编码（如 admin）"
        />
      </Form.Item>
      <Form.Item label="上级角色" name="parentId">
        <TreeSelect
          v-model:value="editForm.parentId"
          :allow-clear="!isEdit"
          :disabled="isEdit"
          :loading="parentLoading"
          :not-found-content="parentLoading ? undefined : '未找到匹配的角色'"
          :tree-data="parentTreeData"
          placeholder="选择上级角色，不选择则为顶级角色"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="排序优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select v-model:value="editForm.status" :options="STATUS_OPTIONS" />
      </Form.Item>
      <!-- 超级管理员仅编辑时维护（新增默认非超管） -->
      <Form.Item v-if="isEdit" label="超级管理员" name="superAdmin">
        <Space>
          <Switch v-model:checked="editForm.superAdmin" />
          <span class="text-xs text-text-secondary">
            开启后拥有全部权限，不受菜单权限与数据范围限制
          </span>
        </Space>
      </Form.Item>
      <div class="mt-2 text-text-tertiary text-xs">
        数据范围、菜单权限请在列表「详情」中通过「分配数据权限 / 分配菜单权限」单独维护
      </div>
    </Form>
  </Spin>
</template>
