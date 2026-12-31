<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { DataScopeType, MdmOrgTreeNode, RoleDTO, RoleUpsertParams } from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Button,
  Form,
  message,
  Select,
  Space,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  DATA_SCOPE_OPTIONS,
  getMdmOrgTreeApi,
  getRoleDetailApi,
  upsertRoleApi,
} from '#/api';
import { normalizeOrgIds } from '#/utils/org';

import RoleBasicInfo from './basic-info.vue';

/** 需要分配数据权限的角色 ID（必填，仅支持已存在的角色） */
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
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);
/** 顶部展示用的角色基本信息 */
const roleInfo = ref<RoleDTO>();

const formRef = ref();
const form = reactive<{
  dataScope: DataScopeType;
  dataScopeOrgIds?: number[];
}>({
  dataScope: 'ALL',
  dataScopeOrgIds: undefined,
});

/** 数据范围下拉选项 */
const DATA_SCOPE_SELECT_OPTIONS = DATA_SCOPE_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));

const formRules: Record<string, RuleObject | RuleObject[]> = {
  dataScope: [{ required: true, message: '请选择数据范围', trigger: 'change' }],
  dataScopeOrgIds: [{ required: true, message: '请选择可见部门', trigger: 'change' }],
};

/** ---------- CUSTOM 数据范围：组织部门（/org/tree 树形多选） ---------- */
interface TreeSelectData {
  children?: TreeSelectData[];
  title: string;
  value: number;
}

const orgTreeData = ref<TreeSelectData[]>([]);

/** 加载组织树（CUSTOM 数据范围候选，仅取启用中的部门） */
async function loadOrgTree() {
  const tree = await getMdmOrgTreeApi({ status: 'ENABLE' });
  const toData = (nodes: MdmOrgTreeNode[]): TreeSelectData[] =>
    nodes.map((node) => {
      const children = toData(node.children ?? []);
      return {
        children: children.length > 0 ? children : undefined,
        title: node.name,
        value: node.id,
      };
    });
  orgTreeData.value = toData(tree);
}

watch(
  () => props.id,
  async (id) => {
    roleName.value = '';
    roleInfo.value = undefined;
    form.dataScope = 'ALL';
    form.dataScopeOrgIds = undefined;
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      // 并行加载：角色详情 + 组织树（候选部门，失败不影响主流程）
      const [detail] = await Promise.all([
        getRoleDetailApi(id),
        loadOrgTree().catch(() => {}),
      ]);
      roleInfo.value = detail;
      roleName.value = detail.name;
      form.dataScope = detail.dataScope ?? 'ALL';
      // 后端可能返回 {value,label} 对象，统一归一化为数字 ID 供 TreeSelect 回显
      form.dataScopeOrgIds = normalizeOrgIds(detail.dataScopeOrgIds);
    } catch {
      message.error('角色详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 保存数据权限 */
async function handleSave() {
  const id = props.id;
  if (id === undefined || !roleName.value) {
    return;
  }
  try {
    await formRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return;
  }
  saving.value = true;
  try {
    const params: RoleUpsertParams = {
      id,
      name: roleName.value,
      dataScope: form.dataScope,
    };
    // CUSTOM 数据范围才回传部门集合（清空自定义部门时传空数组）
    // TreeSelect 的值统一收敛为纯数字 ID 后提交
    params.dataScopeOrgIds =
      form.dataScope === 'CUSTOM'
        ? (normalizeOrgIds(form.dataScopeOrgIds) ?? [])
        : undefined;
    await upsertRoleApi(params);
    message.success('数据权限保存成功');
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
    <div class="mb-3 text-text-secondary text-sm">
      分配数据权限：控制该角色可访问的数据范围与部门
    </div>
    <Form
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="form"
      :rules="formRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="数据范围" name="dataScope">
        <Select v-model:value="form.dataScope" :options="DATA_SCOPE_SELECT_OPTIONS" />
      </Form.Item>
      <!-- CUSTOM 数据范围：选择可见数据的部门 -->
      <Form.Item
        v-if="form.dataScope === 'CUSTOM'"
        label="可见部门"
        name="dataScopeOrgIds"
      >
        <TreeSelect
          v-model:value="form.dataScopeOrgIds"
          :allow-clear="true"
          :tree-data="orgTreeData"
          multiple
          placeholder="选择可访问数据的部门"
          show-checked-strategy="SHOW_ALL"
          tree-check-strictly
          tree-checkable
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
    </Form>

    <div class="mt-4 flex justify-end">
      <Space>
        <Button :loading="saving" type="primary" @click="handleSave">保存</Button>
        <Button :disabled="saving" @click="handleCancel">取消</Button>
      </Space>
    </div>
  </Spin>
</template>
