<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, MdmOrgTreeNode, MdmOrgUpsertParams, AccountDTO } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, InputNumber, message, Select, Spin, TreeSelect } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getMdmOrgDetailApi,
  getMdmOrgTreeApi,
  getAccountListApi,
  upsertMdmOrgApi,
} from '#/api';
import { createEmailRule, createMobileRule } from '#/utils/validate';

/** 编辑时的部门 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
  /** 新增下级部门时预设的上级部门 ID（新增顶级时不传） */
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
  address?: string;
  code?: string;
  email?: string;
  id?: number;
  leaderId?: number;
  mobile?: string;
  name: string;
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
}>({
  name: '',
  code: undefined,
  parentId: undefined,
  priority: 1,
  status: 'ENABLE',
  mobile: undefined,
  email: undefined,
  address: undefined,
  leaderId: undefined,
});

/** 状态下拉选项（org 无 web-options，使用 EnableEnum 内置字典） */
const STATUS_OPTIONS = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));

/** 校验规则随模式变化：新增时部门编码必填，编辑时编码禁用不可改故不校验 */
const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  name: [{ required: true, message: '请输入部门名称', trigger: 'blur' }],
  // 部门编码：新增必填，编辑模式编码不可修改
  code: isEdit.value
    ? []
    : [{ required: true, message: '请输入部门编码', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  // 电话/邮箱：非必填，填了则须通过通用校验（规则见 #/utils/validate）
  mobile: [createMobileRule()],
  email: [createEmailRule()],
}));

/** ---------- 上级部门（/org/tree 树形下拉，本地过滤） ---------- */
const parentLoading = ref(false);
/** 全量部门树（打开表单时加载一次） */
const parentTree = ref<MdmOrgTreeNode[]>([]);

/** 树形下拉数据结构 */
interface TreeSelectData {
  children?: TreeSelectData[];
  title: string;
  value: number;
}

/**
 * 收集以 rootId 为根的子树的全部节点 ID（含自身）
 * @returns 是否找到目标节点
 */
function collectSubtreeIds(
  nodes: MdmOrgTreeNode[],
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

/**
 * 树形下拉数据
 * @description 编辑模式下把「自身 + 后代」整棵子树过滤掉，防止把下级选为上级形成环
 */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excluded = new Set<number>();
  if (isEdit.value && editForm.id !== undefined) {
    collectSubtreeIds(parentTree.value, editForm.id, excluded);
  }
  const toData = (nodes: MdmOrgTreeNode[]): TreeSelectData[] =>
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

/** 加载全量部门树 */
async function loadParents() {
  parentLoading.value = true;
  try {
    parentTree.value = await getMdmOrgTreeApi();
  } finally {
    parentLoading.value = false;
  }
}

/** ---------- 部门主管候选（iam 用户，走 list 按部门过滤） ---------- */
const leaderLoading = ref(false);
/** 部门主管候选用户 */
const leaderOptions = ref<{ label: string; value: number }[]>([]);

/**
 * 加载部门主管候选用户
 * @param orgId 编辑时传当前部门 ID，仅返回该部门直属用户，避免选到其他部门的人
 */
async function loadLeaders(orgId?: number) {
  leaderLoading.value = true;
  try {
    const records = await getAccountListApi(orgId === undefined ? {} : { orgId });
    leaderOptions.value = records.map((item: AccountDTO) => ({
      label: item.nickName || item.accountName,
      value: item.id,
    }));
  } catch {
    leaderOptions.value = [];
  } finally {
    leaderLoading.value = false;
  }
}

/** ---------- 表单 ---------- */

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.parentId = undefined;
  editForm.priority = 1;
  editForm.status = 'ENABLE';
  editForm.mobile = undefined;
  editForm.email = undefined;
  editForm.address = undefined;
  editForm.leaderId = undefined;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 编辑时回填的当前主管（可能不在候选列表中，加载后补入）
    let currentLeaderOption: undefined | { label: string; value: number };
    if (isEdit.value) {
      // 编辑：拉详情回填（上级部门名称由全量树自动展示，无需 needParent）
      loading.value = true;
      try {
        const detail = await getMdmOrgDetailApi(id as number, { needLeader: true });
        editForm.id = detail.id;
        editForm.name = detail.name;
        editForm.code = detail.code || undefined;
        editForm.parentId = detail.parentId ?? undefined;
        editForm.priority = detail.priority ?? 1;
        editForm.status = detail.status ?? 'ENABLE';
        editForm.mobile = detail.mobile || undefined;
        editForm.email = detail.email || undefined;
        editForm.address = detail.address || undefined;
        editForm.leaderId = detail.leaderId ?? undefined;
        // 当前主管可能不在前 100 条候选用户里，补一条保证名称回显
        if (detail.leader?.id !== undefined) {
          currentLeaderOption = {
            label:
              detail.leader.nickName ||
              detail.leader.username ||
              String(detail.leader.id),
            value: detail.leader.id,
          };
        }
      } catch {
        message.error('部门详情加载失败');
      } finally {
        loading.value = false;
      }
    } else if (props.presetParentId !== undefined) {
      // 新增下级部门：预设上级（名称由树形下拉自动展示）
      editForm.parentId = props.presetParentId;
    }
    // 候选部门：加载全量树（编辑时自动过滤自身子树）
    // 候选主管：编辑时按当前部门过滤（避免选到其他部门的人），新增时部门尚不存在则查全部
    await Promise.all([
      loadParents(),
      loadLeaders(isEdit.value ? (id as number) : undefined),
    ]);
    if (
      currentLeaderOption &&
      !leaderOptions.value.some((item) => item.value === currentLeaderOption?.value)
    ) {
      leaderOptions.value.unshift(currentLeaderOption);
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
    const params: MdmOrgUpsertParams = {
      name: editForm.name,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    }
    if (editForm.parentId !== undefined) {
      params.parentId = editForm.parentId;
    }
    if (editForm.priority !== undefined) {
      params.priority = editForm.priority;
    }
    // 状态默认启用（EnableEnum，与 common.ts 内置字典一致）
    params.status = editForm.status ?? 'ENABLE';
    // 空字符串会触发后端参数校验失败，仅传有值字段
    if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.mobile) {
      params.mobile = editForm.mobile;
    }
    if (editForm.email) {
      params.email = editForm.email;
    }
    if (editForm.address) {
      params.address = editForm.address;
    }
    // 部门主管：表单即最终态；编辑时未选表示清空，经 updateNullFields 显式置空（后端 updateById 忽略 null）
    if (editForm.leaderId === undefined) {
      if (isEdit.value) {
        params.updateNullFields = ['leaderId'];
      }
    } else {
      params.leaderId = editForm.leaderId;
    }
    // 审计字段规范：不传创建人/时间、修改人/时间等，由后端注入（见 common.ts）
    await upsertMdmOrgApi(params);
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
      <Form.Item label="部门名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入部门名称" />
      </Form.Item>
      <Form.Item label="部门编码" name="code">
        <!-- 编辑模式不允许修改编码 -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="请输入部门编码（如 IT）"
        />
      </Form.Item>
      <Form.Item label="上级部门" name="parentId">
        <!-- 编辑模式不允许调整上级部门 -->
        <TreeSelect
          v-model:value="editForm.parentId"
          :allow-clear="!isEdit"
          :disabled="isEdit"
          :loading="parentLoading"
          :not-found-content="parentLoading ? undefined : '未找到匹配的部门'"
          :tree-data="parentTreeData"
          placeholder="选择上级部门，不选择则为顶级部门"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="部门主管" name="leaderId">
        <!-- 流程审批人规则「部门主管 / 逐级部门主管」按该字段解析审批人 -->
        <Select
          v-model:value="editForm.leaderId"
          allow-clear
          :loading="leaderLoading"
          :options="leaderOptions"
          :not-found-content="leaderLoading ? undefined : '暂无可选用户'"
          option-filter-prop="label"
          placeholder="选择部门主管（流程审批人规则依赖该字段）"
          show-search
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
      <Form.Item label="联系电话" name="mobile">
        <Input v-model:value="editForm.mobile" placeholder="请输入联系电话" />
      </Form.Item>
      <Form.Item label="邮箱" name="email">
        <Input v-model:value="editForm.email" placeholder="请输入邮箱" />
      </Form.Item>
      <Form.Item label="地址" name="address">
        <Input v-model:value="editForm.address" placeholder="请输入地址" />
      </Form.Item>
    </Form>
  </Spin>
</template>
