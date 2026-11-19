<script setup lang="ts">
import type { RoleTreeNode, UserDTO, UserUpsertParams } from '#/api';

import { ref, watch } from 'vue';

import { Button, Form, message, Space, Spin, Tag, Tree } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getRoleTreeApi,
  getUserDetailApi,
  upsertUserApi,
} from '#/api';

/** 需要分配角色的用户 ID（必填，仅支持已存在的用户） */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 取消（由父级关闭抽屉） */
  cancel: [];
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 顶部展示与保存回填用的用户详情 */
const userInfo = ref<UserDTO>();

/** 角色树节点（a-tree 结构，key 为节点标识） */
interface RoleTreeData {
  children?: RoleTreeData[];
  key: number;
  title: string;
  value: number;
}

/** 角色树候选（上下级树形多选） */
const roleTreeData = ref<RoleTreeData[]>([]);
/** 节点 ID → 祖先链（不含自身），用于“勾选下级默认勾选上级” */
const ancestorsByNode = new Map<number, number[]>();

/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);
/** 勾选的角色 ID（受控维护，任意时刻均为祖先闭包：子选中必含其全部上级） */
const roleIds = ref<number[]>([]);

/** 递归将角色树映射为 a-tree-select 结构 */
function toTreeData(nodes: RoleTreeNode[]): RoleTreeData[] {
  return nodes.map((node) => {
    const children = node.children?.length ? toTreeData(node.children) : undefined;
    return {
      children: children && children.length > 0 ? children : undefined,
      key: node.id,
      title: node.name,
      value: node.id,
    };
  });
}

/** 构建节点 → 祖先链（不含自身）索引，用于“勾选下级默认勾选上级” */
function buildAncestors(nodes: RoleTreeData[]) {
  ancestorsByNode.clear();
  const walk = (list: RoleTreeData[], chain: number[]) => {
    list.forEach((node) => {
      ancestorsByNode.set(node.value, chain);
      walk(node.children ?? [], [...chain, node.value]);
    });
  };
  walk(nodes, []);
}

/** 加载角色树候选 */
async function loadRoleTree() {
  const tree = await getRoleTreeApi({ limitSize: 1000 });
  roleTreeData.value = toTreeData(tree);
  buildAncestors(roleTreeData.value);
}

/**
 * 选中集归一化为“祖先闭包”
 * @description 树为严格模式（父与子独立勾选）：勾选下级时补上其全部上级；
 * 仅勾选上级则不带入下级。任何交互后选中集恒满足“子选中则父必选中”
 */
/** 归一为合法角色 ID（兼容 number / 数字字符串 / { value } / { id } 元素） */
function toRoleId(key: unknown): number | undefined {
  if (typeof key === 'number' || typeof key === 'string') {
    const id = Number(key);
    return Number.isInteger(id) && id > 0 ? id : undefined;
  }
  if (key && typeof key === 'object') {
    const raw = (key as { id?: unknown; value?: unknown }).id ?? (key as { value?: unknown }).value;
    return toRoleId(raw);
  }
  return undefined;
}

/**
 * 选中集归一化为“祖先闭包”的纯数字 ID 数组
 * @description 树为严格模式（父与子独立勾选）：勾选下级时补上其全部上级；
 * 仅勾选上级则不带入下级
 */
function normalizeIds(keys: unknown): number[] {
  const list = Array.isArray(keys) ? keys : [];
  const idSet = new Set<number>();
  list.forEach((key) => {
    const id = toRoleId(key);
    if (id === undefined) {
      return;
    }
    idSet.add(id);
    (ancestorsByNode.get(id) ?? []).forEach((ancestorId) => {
      idSet.add(ancestorId);
    });
  });
  return [...idSet];
}

/** Tree 勾选变化（勾选 checkbox 触发，归一为祖先闭包的 ID 数组） */
function handleCheck(keys?: unknown) {
  roleIds.value = normalizeIds(keys);
}

/** 状态 → 文本 */
function statusText(status?: UserDTO['status']) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

watch(
  () => props.id,
  async (id) => {
    userInfo.value = undefined;
    roleIds.value = [];
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      // 并行加载：角色树候选 + 用户详情（明细用于回显与提交回填）
      const [detail] = await Promise.all([
        getUserDetailApi(id),
        loadRoleTree().catch(() => {}),
      ]);
      userInfo.value = detail;
      // 详情授权按闭包归一（若有孤儿子角色则自动补其上级并一并展示勾选）
      roleIds.value = normalizeIds(detail.roles?.map((item) => item.id) ?? []);
    } catch {
      message.error('用户详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 保存角色分配
 * @description 仅整体替换角色；岗位等其余字段按详情原值回填，避免后端全量覆盖误清其它关联
 */
async function handleSave() {
  const detail = userInfo.value;
  if (!detail) {
    return;
  }
  saving.value = true;
  try {
    const params: UserUpsertParams = {
      id: detail.id,
      username: detail.username,
      appId: detail.appId,
      // orgId 单值直属部门：null 表示不更新（保持原部门）
      orgId: null,
      // 岗位编码全量覆盖：原值回填避免被清空
      postCodes: detail.postCodes ?? [],
      // 角色全量覆盖：受控值为纯数字 ID（已为祖先闭包）
      roleIds: roleIds.value,
      status: detail.status ?? 'ENABLE',
    };
    // 其余可空字段有值则回填，避免后端全量覆盖处理时误清
    if (detail.nickName) {
      params.nickName = detail.nickName;
    }
    if (detail.gender) {
      params.gender = detail.gender;
    }
    if (detail.email) {
      params.email = detail.email;
    }
    if (detail.phone) {
      params.phone = detail.phone;
    }
    await upsertUserApi(params);
    message.success('角色分配成功');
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
    <template v-if="userInfo">
      <!-- 分配对象 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">分配对象</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ userInfo.username }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">昵称</div>
            <div class="mt-1 break-all text-sm">{{ userInfo.nickName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="userInfo.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(userInfo.status) }}
              </Tag>
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 角色树选择 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">角色分配</span>
        </div>
        <Form :label-col="{ span: 5 }" :wrapper-col="{ span: 19 }">
          <Form.Item
            label="角色"
            extra="角色为上下级树：勾选下级角色会默认连同其全部上级一并分配；仅勾选上级则只分配上级本身。保存后整体替换，未勾选的角色将从该用户移除"
          >
            <Tree
              v-if="roleTreeData.length"
              :checked-keys="roleIds"
              checkable
              :tree-check-strictly="true"
              :tree-data="roleTreeData"
              tree-default-expand-all
              @check="handleCheck"
            />
            <div v-else class="text-xs text-muted-foreground">暂无可选角色</div>
          </Form.Item>
        </Form>
      </section>
    </template>

    <div class="mt-4 flex justify-end">
      <Space>
        <Button :loading="saving" type="primary" @click="handleSave">保存</Button>
        <Button :disabled="saving" @click="handleCancel">取消</Button>
      </Space>
    </div>
  </Spin>
</template>
