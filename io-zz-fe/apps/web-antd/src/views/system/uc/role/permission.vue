<script setup lang="ts">
import type { AppDTO, ResourceDTO, RoleDTO } from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, Empty, message, Select, Space, Spin, Tree } from 'ant-design-vue';

import {
  collectResourceIds,
  getAppPageApi,
  getResourceTreeApi,
  getRoleDetailApi,
  upsertRoleApi,
} from '#/api';

import RoleBasicInfo from './basic-info.vue';

/** 需要分配菜单权限的角色 ID（必填，仅支持已存在的角色） */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 取消（由父级关闭抽屉） */
  cancel: [];
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const roleName = ref('');
/** 顶部展示用的角色基本信息 */
const roleInfo = ref<RoleDTO>();
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const appOptions = ref<AppDTO[]>([]);
/** 当前权限树所属应用 */
const permAppId = ref<number>();
/** 当前应用资源树 */
const permTree = ref<ResourceDTO[]>([]);
/** 当前应用全部资源 ID（用于区分“本应用授权”与“跨应用授权”） */
const appResourceIds = ref<number[]>([]);
/** 勾选（受控）与半选 key */
const checkedPermIds = ref<number[]>([]);
const halfPermIds = ref<number[]>([]);
/** 权限树展开的 key */
const expandedPermKeys = ref<number[]>([]);
/** 编辑时从详情带回的原始全量资源 ID（含其它应用，保存时做合并） */
const originalResourceIds = ref<number[]>([]);

/** 权限树是否可编辑（需已选择应用） */
const permReady = computed(() => permAppId.value !== undefined);

/** a-tree 节点结构 */
interface PermTreeNode {
  children?: PermTreeNode[];
  key: number;
  title: string;
}

/** 将资源树转换为 a-tree 数据结构 */
const permTreeData = computed<PermTreeNode[]>(() => {
  const toData = (nodes: ResourceDTO[]): PermTreeNode[] =>
    nodes.map((node) => ({
      children: node.children?.length ? toData(node.children) : undefined,
      key: node.id,
      title: node.name,
    }));
  return toData(permTree.value);
});

/** 加载应用列表（取第一个作为默认权限树应用） */
async function loadApps() {
  try {
    const res = await getAppPageApi({ page: 1, pageSize: 100 });
    appOptions.value = res.records;
  } catch {
    appOptions.value = [];
  }
}

/**
 * 计算回显勾选状态（避免父子联动把未授权节点误勾）
 * @description 角色授权集合中可能包含“半选父级”：父级为维持菜单链路而被授权，
 * 但其下仅部分子级被授权。若把授权集合整体作为 checkedKeys 传给 a-tree，
 * rc-tree 会把父级勾选向下传导，导致未授权的子孙节点也被勾选（“无权限却勾上”）。
 * 处理规则：
 * - 仅当节点整棵子树都已授权（自身 + 全部子孙 ∈ 授权集合）时才显式勾选；
 * - 已授权但子树未全覆盖的父级不进入勾选集（界面按已勾选子级自动呈半选），
 *   记入 halfPermIds 随保存提交，保证“打开后未改动直接保存”时授权语义与回显一致
 */
function resolveCheckedState(
  nodes: ResourceDTO[],
  authorized: Set<number>,
): { checked: number[]; half: number[] } {
  const checked: number[] = [];
  const half: number[] = [];
  /** 后序遍历：返回该层节点是否全部“整棵子树已授权” */
  const walk = (list: ResourceDTO[]): boolean => {
    let allCovered = true;
    for (const node of list) {
      const childrenCovered = node.children?.length
        ? walk(node.children)
        : authorized.has(node.id);
      const covered = authorized.has(node.id) && childrenCovered;
      if (covered) {
        checked.push(node.id);
      } else if (authorized.has(node.id)) {
        // 已授权但存在未授权后代：不做显式勾选，交由组件按已勾选子级呈现半选
        half.push(node.id);
      }
      if (!covered) {
        allCovered = false;
      }
    }
    return allCovered;
  };
  walk(nodes);
  return { checked, half };
}

/**
 * 加载指定应用资源树并回显该应用已授权的勾选状态
 * @description 角色可能持有多个应用的资源授权；此处仅展示/编辑
 * 当前所选应用那部分，跨应用的授权在保存时合并保留
 */
async function loadPermTree(appId?: number) {
  if (appId === undefined) {
    permTree.value = [];
    appResourceIds.value = [];
    checkedPermIds.value = [];
    halfPermIds.value = [];
    expandedPermKeys.value = [];
    return;
  }
  const res = await getResourceTreeApi({ appId });
  permTree.value = res;
  appResourceIds.value = collectResourceIds(res);
  // 回显：原始授权 ∩ 当前应用资源 = 当前应用候选授权集，
  // 再按“整棵子树已授权才显式勾选”归一化，避免父子联动误勾未授权子孙
  const appSet = new Set(appResourceIds.value);
  const authorizedIds = originalResourceIds.value.filter((id) => appSet.has(id));
  const { checked, half } = resolveCheckedState(res, new Set(authorizedIds));
  checkedPermIds.value = checked;
  halfPermIds.value = half;
  expandedPermKeys.value = appResourceIds.value;
}

/** 勾选变化（父子联动：checked ∪ halfChecked 一并记录） */
function handlePermCheck(
  checked: (number | string)[] | { checked: (number | string)[] },
  info: { halfCheckedKeys?: (number | string)[] },
) {
  const keys = Array.isArray(checked) ? checked : checked.checked;
  checkedPermIds.value = keys.map(Number);
  halfPermIds.value = (info.halfCheckedKeys ?? []).map(Number);
}

/** 展开/收起变化 */
function handlePermExpand(keys: readonly (number | string)[]) {
  expandedPermKeys.value = keys.map(Number);
}

/** 切换权限树应用 */
function handleChangePermApp() {
  loadPermTree(permAppId.value);
}

watch(
  () => props.id,
  async (id) => {
    // 重置状态
    roleName.value = '';
    roleInfo.value = undefined;
    originalResourceIds.value = [];
    appOptions.value = [];
    permAppId.value = undefined;
    permTree.value = [];
    appResourceIds.value = [];
    checkedPermIds.value = [];
    halfPermIds.value = [];
    expandedPermKeys.value = [];
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      // 并行加载：角色详情（含授权资源）+ 应用列表（失败不影响主流程）
      const [detail] = await Promise.all([getRoleDetailApi(id), loadApps()]);
      roleInfo.value = detail;
      roleName.value = detail.name;
      originalResourceIds.value = detail.resourceIds ?? [];
      // 默认以第一个应用作为权限树（若无应用则暂不展示）
      if (appOptions.value.length) {
        permAppId.value = appOptions.value[0]?.id ?? undefined;
        await loadPermTree(permAppId.value);
      }
    } catch {
      message.error('角色权限加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 保存菜单权限 */
async function handleSave() {
  const id = props.id;
  if (id === undefined || !roleName.value) {
    return;
  }
  // 无应用时资源无从归属，禁止提交（避免空集合清空角色全部授权）
  if (!permReady.value) {
    message.warning('暂无可授权的应用，请先在应用管理中维护');
    return;
  }
  saving.value = true;
  try {
    // 当前应用勾选结果
    const currentIds = [
      ...new Set([...checkedPermIds.value, ...halfPermIds.value]),
    ];
    const appSet = new Set(appResourceIds.value);
    // 合并保留其它应用原始授权，仅覆盖当前应用的授权
    const mergedIds = [
      ...originalResourceIds.value.filter((id2) => !appSet.has(id2)),
      ...currentIds,
    ];
    await upsertRoleApi({
      id,
      name: roleName.value,
      resourceIds: mergedIds,
    });
    message.success('菜单权限保存成功');
    emit('success');
  } finally {
    saving.value = false;
  }
}

/** 取消 */
function handleCancel() {
  emit('cancel');
}
</script>

<template>
  <Spin :spinning="loading">
    <!-- 顶部展示角色基本信息 -->
    <RoleBasicInfo v-if="roleInfo" :role="roleInfo" class="mb-3" />
    <div class="mb-2 text-text-secondary text-sm">
      分配菜单权限：按应用授权，切换应用仅编辑该应用资源授权，保存时自动合并保留其它应用的授权
    </div>
    <div class="mb-2 flex items-center gap-2">
      <Select
        v-model:value="permAppId"
        :allow-clear="false"
        :disabled="!appOptions.length"
        :options="appOptions.map((item) => ({ label: item.name, value: item.id }))"
        class="w-64"
        placeholder="请选择应用"
        @change="handleChangePermApp"
      />
      <span v-if="!appOptions.length" class="text-text-tertiary text-xs">
        暂无应用，请先在应用管理中维护
      </span>
    </div>
    <div
      class="border-color-split overflow-auto border p-2"
      style="max-height: 380px"
    >
      <Spin :spinning="loading">
        <Tree
          v-if="permReady && permTree.length"
          :checkable="true"
          :checked-keys="checkedPermIds"
          :expanded-keys="expandedPermKeys"
          :tree-data="permTreeData"
          @check="handlePermCheck"
          @expand="handlePermExpand"
        />
        <Empty
          v-else-if="!loading"
          :description="permReady ? '该应用暂无菜单资源' : '暂无可授权的资源'"
        />
      </Spin>
    </div>

    <div class="mt-4 flex justify-end">
      <Space>
        <Button :loading="saving" type="primary" @click="handleSave">保存</Button>
        <Button :disabled="saving" @click="handleCancel">取消</Button>
      </Space>
    </div>
  </Spin>
</template>
