<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { DataScopeType, EnableStatus, RoleTreeNode } from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getRoleDataScopeOptions,
  getRoleStatusOptions,
  getRoleTreeApi,
} from '#/api';

import RoleDetail from './detail.vue';
import RolePermission from './permission.vue';
import RoleScope from './scope.vue';
import RoleUpsert from './upsert.vue';

/** 查询表单（本地过滤：角色量不大，且后端 name 为精确匹配） */
const queryForm = reactive<{
  name?: string;
  status?: EnableStatus;
}>({
  name: undefined,
  status: undefined,
});

const loading = ref(false);
const records = ref<RoleTreeNode[]>([]);

/** 展开的行（默认全部展开） */
const expandedRowKeys = ref<number[]>([]);

/** 字典选项 */
const statusOptions = ref<{ label: string; value: string }[]>([]);
const dataScopeOptions = ref<{ label: string; value: string }[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉（仅基本信息） ---------- */
const upsertOpen = ref(false);
/** 编辑时的角色 ID，undefined 表示新增 */
const upsertId = ref<number>();
/** 新增下级角色时预设的父角色 ID */
const presetParentId = ref<number>();

/** ---------- 菜单权限抽屉 ---------- */
const permOpen = ref(false);
const permId = ref<number>();

/** ---------- 数据权限抽屉 ---------- */
const scopeOpen = ref(false);
const scopeId = ref<number>();

/** 列表列定义（树形表格，首列为角色名称） */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '角色名称', minWidth: 200 },
  { dataIndex: 'code', key: 'code', title: '角色编码', width: 120 },
  { dataIndex: 'dataScope', key: 'dataScope', title: '数据范围', width: 140 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 140 },
];

/** 是否为超级管理员角色 */
function isSuperAdmin(record: RoleTreeNode): boolean {
  return record.features?.includes('SUPER_ADMIN') ?? false;
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.value === status)?.label ?? status ?? '-'
  );
}

/** 数据范围 → 文本 */
function dataScopeText(scope?: DataScopeType) {
  return (
    dataScopeOptions.value.find((item) => item.value === scope)?.label ?? scope ?? '-'
  );
}

/** 收集整棵树的所有节点 ID */
function collectIds(nodes: RoleTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: RoleTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

/** 加载角色树 */
async function loadData() {
  loading.value = true;
  try {
    records.value = await getRoleTreeApi({ limitSize: 1000 });
    // 每次加载后默认展开全部节点
    expandedRowKeys.value = collectIds(records.value);
  } finally {
    loading.value = false;
  }
}

/** 本地过滤后的树（名称模糊 + 状态精确） */
const filteredTreeData = computed<RoleTreeNode[]>(() => {
  const nameLike = queryForm.name?.trim().toLowerCase();
  const type = queryForm.status;
  const filter = (nodes: RoleTreeNode[]): RoleTreeNode[] => {
    const result: RoleTreeNode[] = [];
    for (const node of nodes) {
      const children = node.children?.length ? filter(node.children) : undefined;
      const matchName = !nameLike || node.name.toLowerCase().includes(nameLike);
      const matchStatus = !type || node.status === type;
      const keep = (matchName && matchStatus) || (children && children.length > 0);
      if (keep) {
        result.push({ ...node, children });
      }
    }
    return result;
  };
  return filter(records.value);
});

/** 查询 */
function handleSearch() {
  // 本地过滤，无需额外请求
}

/** 重置 */
function handleReset() {
  queryForm.name = undefined;
  queryForm.status = undefined;
}

/** 展开/收起变化 */
function handleExpandedRowsChange(keys: readonly (number | string)[]) {
  expandedRowKeys.value = keys as number[];
}

/** 打开详情抽屉 */
function openDetail(row: RoleTreeNode) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉（顶级角色） */
function openCreate() {
  upsertId.value = undefined;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

/** 打开新增抽屉（新增下级角色） */
function openCreateChild(row: RoleTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}

/** 打开修改抽屉（仅基本信息） */
function openEdit(row: RoleTreeNode) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 详情抽屉内发起修改（先关闭详情，避免抽屉叠加） */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 详情抽屉内发起分配菜单权限 */
function goPermFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  permId.value = id;
  permOpen.value = true;
}

/** 详情抽屉内发起分配数据权限 */
function goScopeFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  scopeId.value = id;
  scopeOpen.value = true;
}

/** 操作列直接打开「分配菜单权限」 */
function openPerm(row: RoleTreeNode) {
  permId.value = row.id;
  permOpen.value = true;
}

/** 操作列直接打开「分配数据权限」 */
function openScope(row: RoleTreeNode) {
  scopeId.value = row.id;
  scopeOpen.value = true;
}

/** 基本信息保存成功：关闭抽屉并刷新树 */
/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof RoleUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 菜单权限保存成功 */
function handlePermSuccess() {
  permOpen.value = false;
  loadData();
}

/** 数据权限保存成功 */
function handleScopeSuccess() {
  scopeOpen.value = false;
  loadData();
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(async () => {
  // 字典优先取 /role/web-options（模块内已缓存），失败自动兜底内置字典
  const [statuses, scopes] = await Promise.all([
    getRoleStatusOptions(),
    getRoleDataScopeOptions(),
  ]);
  statusOptions.value = statuses.map((item) => ({ label: item.name, value: item.code }));
  dataScopeOptions.value = scopes.map((item) => ({ label: item.name, value: item.code }));
  await loadData();
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="角色名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-56"
            placeholder="请输入角色名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            :allow-clear="true"
            :options="statusOptions"
            class="w-40"
            placeholder="请选择状态"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头新增 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增角色</Button>
      </div>

      <!-- 树形表格（不分页） -->
      <Table
        :columns="columns"
        :data-source="filteredTreeData"
        :expanded-row-keys="expandedRowKeys"
        :loading="loading"
        :pagination="false"
        row-key="id"
        size="small"
        @expanded-rows-change="handleExpandedRowsChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'name'">
            <div class="flex items-center gap-2">
              <span>{{ record.name }}</span>
              <Tag v-if="isSuperAdmin(record as RoleTreeNode)" color="gold">
                超管
              </Tag>
            </div>
          </template>
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'dataScope'">
            {{ dataScopeText(record.dataScope) }}
          </template>
          <template v-if="column.key === 'status'">
            <template v-if="record.status">
              <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(record.status) }}
              </Tag>
            </template>
            <template v-else>-</template>
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as RoleTreeNode)">详情</Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="addChild" @click="openCreateChild(record as RoleTreeNode)">
                      新增下级
                    </Menu.Item>
                    <Menu.Item key="edit" @click="openEdit(record as RoleTreeNode)">修改</Menu.Item>
                    <Menu.Item key="perm" @click="openPerm(record as RoleTreeNode)">
                      分配菜单权限
                    </Menu.Item>
                    <Menu.Item key="scope" @click="openScope(record as RoleTreeNode)">
                      分配数据权限
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="角色详情"
      width="620px"
    >
      <RoleDetail :id="detailId" />
      <template #footer>
        <Space wrap>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goPermFromDetail">分配菜单权限</Button>
          <Button type="primary" @click="goScopeFromDetail">分配数据权限</Button>
          <Button @click="goEditFromDetail">修改基本信息</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉（仅基本信息） -->
    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="
        upsertId === undefined
          ? presetParentId === undefined
            ? '新增角色'
            : '新增下级角色'
          : '修改角色'
      "
      width="520px"
    >
      <RoleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :preset-parent-id="presetParentId"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 分配菜单权限（独立页面） -->
    <Drawer
      v-model:open="permOpen"
      destroy-on-close
      placement="right"
      title="分配菜单权限"
      width="680px"
    >
      <RolePermission :id="permId" @cancel="permOpen = false" @success="handlePermSuccess" />
    </Drawer>

    <!-- 分配数据权限（独立页面） -->
    <Drawer
      v-model:open="scopeOpen"
      destroy-on-close
      placement="right"
      title="分配数据权限"
      width="620px"
    >
      <RoleScope :id="scopeId" @cancel="scopeOpen = false" @success="handleScopeSuccess" />
    </Drawer>
  </Page>
</template>
