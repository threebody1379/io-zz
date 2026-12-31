<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AppDTO, ResourceDTO, ResourceType } from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { IconifyIcon } from '@vben/icons';

import {
  Button,
  Card,
  Col,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  message,
  Modal,
  Row,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
  Tree,
} from 'ant-design-vue';

import {
  collectResourceIds,
  getAppListApi,
  getResourceTreeApi,
  getResourceTypeOptions,
  upsertResourceApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import ResourceDetail from './detail.vue';
import ResourceUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  name?: string;
  resourceType?: ResourceType;
}>({
  name: undefined,
  resourceType: undefined,
});

const appOptions = ref<AppDTO[]>([]);
const selectedAppId = ref<number>();

/** 左侧目录加载中 */
const loading = ref(false);
/** 右侧子树加载中 */
const treeLoading = ref(false);
/** 左侧目录树（仅保留 resourceType = M 的目录及其嵌套子目录） */
const directoryList = ref<ResourceDTO[]>([]);
/** 左侧目录树展开节点 ID */
const directoryExpandedKeys = ref<number[]>([]);
/** 当前选中目录 */
const selectedDirId = ref<number>();
/** 右侧表格数据：点击目录后 /resource/tree 返回的子孙树 */
const rightTreeData = ref<ResourceDTO[]>([]);
/** 完整资源树（同应用，供新增/编辑选择上级资源） */
const parentTreeData = ref<ResourceDTO[]>([]);
const expandedKeys = ref<number[]>([]);
const typeOptions = ref<{ label: string; value: string }[]>([]);

const upsertVisible = ref(false);
const upsertId = ref<number>();
const upsertParentId = ref<number>();
const upsertType = ref<ResourceType | undefined>('M');

/** ---------- 详情抽屉 ---------- */
const detailVisible = ref(false);
const detailId = ref<number>();

const selectedDirectory = computed(() =>
  findInTree(directoryList.value, selectedDirId.value),
);

const filteredTreeData = computed<ResourceDTO[]>(() => {
  return filterTree(
    rightTreeData.value,
    queryForm.name,
    queryForm.resourceType,
  );
});

function filterTree(
  nodes: ResourceDTO[],
  name?: string,
  type?: ResourceType,
): ResourceDTO[] {
  const result: ResourceDTO[] = [];
  const nameLike = name?.trim().toLowerCase();
  for (const node of nodes) {
    const children = node.children?.length
      ? filterTree(node.children, name, type)
      : undefined;
    const matchName = !nameLike || node.name.toLowerCase().includes(nameLike);
    const matchType = !type || node.resourceType === type;
    const keep = (matchName && matchType) || (children && children.length > 0);
    if (keep) {
      result.push({ ...node, children });
    }
  }
  return result;
}

/** 查询（本地过滤，无需额外请求） */
function handleSearch() {}

/** 重置 */
function handleReset() {
  queryForm.name = undefined;
  queryForm.resourceType = undefined;
}

/** 在树中按 ID 递归查找节点 */
function findInTree(nodes: ResourceDTO[], id?: number): ResourceDTO | undefined {
  if (id === undefined) {
    return undefined;
  }
  for (const node of nodes) {
    if (node.id === id) {
      return node;
    }
    if (node.children?.length) {
      const found = findInTree(node.children, id);
      if (found) {
        return found;
      }
    }
  }
  return undefined;
}

/** 取目录树中的第一个目录节点 */
function findFirstDirectory(nodes: ResourceDTO[]): ResourceDTO | undefined {
  for (const node of nodes) {
    if (node.resourceType === 'M') {
      return node;
    }
  }
  return undefined;
}

function typeText(type: ResourceType) {
  switch (type) {
    case 'C': {
      return '菜单';
    }
    case 'F': {
      return '按钮';
    }
    case 'M': {
      return '目录';
    }
    default: {
      return type;
    }
  }
}

function typeColor(type: ResourceType) {
  switch (type) {
    case 'C': {
      return 'blue';
    }
    case 'F': {
      return 'orange';
    }
    case 'M': {
      return 'green';
    }
    default: {
      return 'default';
    }
  }
}

/** 是否为外链菜单（后端特性 EXTERNAL_LINK 启用） */
function isExternalLink(record: ResourceDTO): boolean {
  return record.features?.includes('EXTERNAL_LINK') ?? false;
}

function normalizeIcon(icon?: string): string {
  if (!icon) {
    return 'lucide:file-text';
  }
  if (icon.includes(':')) {
    return icon;
  }
  const map: Record<string, string> = {
    client: 'lucide:monitor',
    folder: 'lucide:folder',
    home: 'lucide:house',
    lock: 'lucide:lock',
    menu: 'lucide:menu',
    org: 'lucide:building-2',
    post: 'lucide:briefcase',
    role: 'lucide:shield',
    setting: 'lucide:settings',
    user: 'lucide:users',
  };
  return map[icon] ?? `lucide:${icon}`;
}

/** 资源节点图标：有图标值用图标，无图标按类型兜底（目录/菜单/按钮） */
function resourceIcon(record: ResourceDTO): string {
  if (record.icon) {
    return normalizeIcon(record.icon);
  }
  switch (record.resourceType) {
    case 'C': {
      return 'lucide:menu';
    }
    case 'F': {
      return 'lucide:mouse-pointer-click';
    }
    case 'M': {
      return 'lucide:folder';
    }
    default: {
      return 'lucide:file-text';
    }
  }
}

async function loadApps() {
  try {
    const list = await getAppListApi();
    appOptions.value = list;
    if (list.length > 0 && !selectedAppId.value) {
      selectedAppId.value = list[0]?.id;
    }
  } catch {
    // ignore
  }
}

/**
 * 加载左侧目录树：POST /resource/tree { appId, resourceType: 'M' } 仅返回目录(M)构成的树
 */
async function loadDirectories() {
  if (!selectedAppId.value) {
    directoryList.value = [];
    directoryExpandedKeys.value = [];
    return;
  }
  loading.value = true;
  try {
    // resourceType = M：后端仅返回目录构成的树
    const tree = await getResourceTreeApi({
      appId: selectedAppId.value,
      resourceType: 'M',
    });
    directoryList.value = tree;
    // 默认展开全部目录节点
    directoryExpandedKeys.value = collectResourceIds(tree);
    // 已选目录失效（首次进入/切换应用）则默认选中第一个目录
    if (!findInTree(tree, selectedDirId.value)) {
      selectedDirId.value = findFirstDirectory(tree)?.id;
    }
    // 目录树就绪后，按选中目录加载右侧树（无目录则清空）
    if (selectedDirId.value) {
      await loadRightTree(selectedDirId.value);
    } else {
      rightTreeData.value = [];
    }
  } finally {
    loading.value = false;
  }
}

/**
 * 加载同应用完整资源树（供上级资源选择）
 */
async function loadParentTree() {
  if (!selectedAppId.value) {
    parentTreeData.value = [];
    return;
  }
  parentTreeData.value = await getResourceTreeApi({
    appId: selectedAppId.value,
  });
}

/**
 * 点击目录后加载该目录的子孙树：POST /resource/tree { appId, rootId: 目录ID }
 */
async function loadRightTree(dirId?: number) {
  if (!selectedAppId.value || dirId === undefined) {
    rightTreeData.value = [];
    return;
  }
  treeLoading.value = true;
  try {
    rightTreeData.value = await getResourceTreeApi({
      appId: selectedAppId.value,
      rootId: dirId,
    });
  } finally {
    treeLoading.value = false;
  }
}

/**
 * 刷新左侧目录树与右侧树
 * @description parentTree 不再随页面加载，改为打开新增/编辑抽屉时按需加载
 */
async function refreshAll() {
  await loadDirectories();
}

/** 点击左侧目录树节点：选中目录并加载右侧该目录的子孙树 */
function handleDirectorySelect(keys: (number | string)[]) {
  const key = keys[0];
  if (key === undefined) {
    return;
  }
  const dir = findInTree(directoryList.value, Number(key));
  if (dir) {
    selectedDirId.value = dir.id;
    loadRightTree(dir.id);
  }
}

/** 目录树节点展开/收起 */
function handleDirectoryExpand(keys: (number | string)[]) {
  directoryExpandedKeys.value = keys.map(Number);
}

function handleChangeApp() {
  selectedDirId.value = undefined;
  rightTreeData.value = [];
  refreshAll();
}

async function openAddDirectory() {
  await loadParentTree();
  upsertId.value = undefined;
  upsertParentId.value = selectedDirId.value;
  upsertType.value = 'M';
  upsertVisible.value = true;
}

async function openAddMenu() {
  await loadParentTree();
  upsertId.value = undefined;
  upsertParentId.value = selectedDirId.value;
  upsertType.value = 'C';
  upsertVisible.value = true;
}

async function openEdit(row: ResourceDTO) {
  await loadParentTree();
  upsertId.value = row.id;
  upsertParentId.value = undefined;
  upsertType.value = undefined;
  upsertVisible.value = true;
}

/** 打开详情抽屉 */
function openDetail(row: ResourceDTO) {
  detailId.value = row.id;
  detailVisible.value = true;
}

/** 从详情抽屉发起修改 */
async function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailVisible.value = false;
  await loadParentTree();
  upsertId.value = id;
  upsertParentId.value = undefined;
  upsertType.value = undefined;
  upsertVisible.value = true;
}

async function openAddChild(row: ResourceDTO) {
  await loadParentTree();
  upsertId.value = undefined;
  upsertParentId.value = row.id;
  upsertType.value = row.resourceType === 'M' ? 'C' : 'F';
  upsertVisible.value = true;
}

/** 统计树中某节点的子孙节点总数（用于禁用前提示） */
function countDescendants(nodes: ResourceDTO[], id: number): number {
  for (const node of nodes) {
    if (node.id === id) {
      return countTreeNodes(node.children);
    }
    if (node.children?.length) {
      const count = countDescendants(node.children, id);
      if (count >= 0) {
        return count;
      }
    }
  }
  return -1;
}

function countTreeNodes(nodes?: ResourceDTO[]): number {
  if (!nodes?.length) {
    return 0;
  }
  return nodes.reduce((sum, node) => sum + 1 + countTreeNodes(node.children), 0);
}

/**
 * 状态开关（走 /resource/upsert）
 * @description 后端通过 RESOURCE_UPSERTED 事件处理级联：
 * - 禁用：该资源及其全部子孙资源一并禁用
 * - 启用：该资源及其全部上级资源一并启用
 */
function handleToggleStatus(checked: boolean, record: ResourceDTO) {
  const enable = checked;
  const content = enable
    ? `启用【${record.name}】后，其所有上级资源也将一并被启用，确定要启用吗？`
    : (() => {
        const count = countDescendants(rightTreeData.value, record.id);
        return count > 0
          ? `禁用【${record.name}】后，其下 ${count} 个下级资源也将一并被禁用，确定要禁用吗？`
          : `确定要禁用【${record.name}】吗？`;
      })();
  Modal.confirm({
    content,
    okText: enable ? '启用' : '禁用',
    title: enable ? '确认启用' : '确认禁用',
    async onOk() {
      try {
        await upsertResourceApi({
          id: record.id,
          name: record.name,
          resourceType: record.resourceType,
          status: enable ? 'ENABLE' : 'DISABLE',
        });
        message.success(enable ? '已启用' : '已禁用');
        await refreshAll();
      } catch {
        // 错误提示由 request 拦截器统一处理
      }
    },
  });
}

function toggleExpandAll() {
  expandedKeys.value =
    expandedKeys.value.length > 0
      ? []
      : collectResourceIds(filteredTreeData.value);
}

function handleExpand(expanded: boolean, record: ResourceDTO) {
  expandedKeys.value = expanded
    ? [...expandedKeys.value, record.id]
    : expandedKeys.value.filter((id) => id !== record.id);
}

const columns: TableColumnsType<ResourceDTO> = [
  {
    dataIndex: 'name',
    key: 'name',
    title: '资源名称',
    width: 180,
  },
  {
    dataIndex: 'resourceType',
    key: 'resourceType',
    title: '类型',
    width: 90,
  },
  {
    dataIndex: 'status',
    key: 'status',
    title: '状态',
    width: 90,
  },
  {
    dataIndex: 'path',
    key: 'path',
    title: '路由地址',
    ellipsis: true,
    width: 400,
  },
  {
    dataIndex: 'permission',
    key: 'permission',
    title: '权限标识',
    ellipsis: true,
    width: 200,
  },
  {
    dataIndex: 'priority',
    key: 'priority',
    title: '排序',
    width: 80,
  },
  {
    align: 'right',
    fixed: 'right',
    key: 'operation',
    title: '操作',
    width: 220,
  },
];

onMounted(async () => {
  const options = await getResourceTypeOptions();
  typeOptions.value = options.map((item) => ({
    label: item.name,
    value: item.code,
  }));
  await loadApps();
  await refreshAll();
});
</script>

<template>
  <div class="h-full p-4">
    <Row :gutter="16" class="h-full">
      <!-- 左侧目录列表 -->
      <Col :span="5" class="h-full">
        <Card class="h-full" title="目录">
          <Select
            v-model:value="selectedAppId"
            :allow-clear="false"
            :options="appOptions.map((item) => ({ label: item.name, value: item.id }))"
            class="mb-4 w-full"
            placeholder="请选择应用"
            @change="handleChangeApp"
          />
          <Tree
            v-if="directoryList.length"
            :block-node="true"
            :expanded-keys="directoryExpandedKeys"
            :field-names="{ children: 'children', key: 'id', title: 'name' }"
            :loading="loading"
            :selected-keys="selectedDirId === undefined ? [] : [selectedDirId]"
            :tree-data="directoryList"
            class="resource-dir-tree"
            @expand="handleDirectoryExpand"
            @select="handleDirectorySelect"
          >
            <!-- ant-design-vue 4.2 的 titleRender 未实现（源码中被注释），
                 自定义节点标题必须使用 #title 插槽；插槽入参为展开后的节点数据 -->
            <template #title="node">
              <span class="dir-title flex w-full min-w-0 items-center gap-2">
                <IconifyIcon
                  :icon="normalizeIcon(node.icon ?? 'folder')"
                  class="shrink-0 text-base"
                />
                <span class="min-w-0 flex-1 truncate text-left">
                  {{ node.name ?? '' }}
                </span>
                <Button
                  class="dir-actions shrink-0"
                  size="small"
                  type="text"
                  @click.stop="openEdit(node as ResourceDTO)"
                >
                  <template #icon>
                    <IconifyIcon class="text-sm" icon="lucide:square-pen" />
                  </template>
                </Button>
              </span>
            </template>
          </Tree>
          <div
            v-else-if="!loading"
            class="py-10 text-center text-text-tertiary"
          >
            暂无目录
          </div>
        </Card>
      </Col>

      <!-- 右侧菜单树 -->
      <Col :span="19" class="h-full">
        <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
          <Form.Item label="资源名称" name="name">
            <Input
              v-model:value="queryForm.name"
              allow-clear
              class="w-60"
              placeholder="请输入资源名称"
              @press-enter="handleSearch"
            />
          </Form.Item>
          <Form.Item label="资源类型" name="resourceType">
            <Select
              v-model:value="queryForm.resourceType"
              allow-clear
              :options="typeOptions"
              class="w-48"
              placeholder="请选择资源类型"
            />
          </Form.Item>
        </QueryCard>

        <TableCard>
          <template #actions>
            <!-- 拆分为两个独立按钮，去掉 Dropdown.Button 默认的「…」下拉触发器 -->
            <Button type="primary" @click="openAddMenu">新增菜单</Button>
            <Button @click="openAddDirectory">新增目录</Button>
            <Button @click="toggleExpandAll">
              {{ expandedKeys.length ? '收起全部' : '展开全部' }}
            </Button>
          </template>

          <template #extra>
            <span class="text-text-tertiary">
              当前目录：{{ selectedDirectory?.name ?? '-' }}
            </span>
          </template>

          <Table
            children-column-name="children"
            :columns="columns"
            :data-source="filteredTreeData"
            :expanded-row-keys="expandedKeys"
            :loading="treeLoading"
            :pagination="false"
            :row-key="(record) => record.id"
            @expand="handleExpand"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'name'">
                <div class="flex items-center gap-2">
                  <IconifyIcon
                    :icon="resourceIcon(record as ResourceDTO)"
                    class="text-base"
                  />
                  <span>{{ record.name }}</span>
                </div>
              </template>

              <template v-if="column.key === 'resourceType'">
                <Tag :color="typeColor(record.resourceType)">
                  {{ typeText(record.resourceType) }}
                </Tag>
              </template>

              <template v-if="column.key === 'status'">
                <Switch
                  :checked="record.status === 'ENABLE'"
                  checked-children="启"
                  size="small"
                  un-checked-children="停"
                  @change="(checked) => handleToggleStatus(!!checked, record as ResourceDTO)"
                />
              </template>

              <template v-if="column.key === 'path'">
                <Tooltip :title="record.path">
                  <div class="flex items-center gap-1">
                    <span class="truncate">{{ record.path ?? '-' }}</span>
                    <Tag
                      v-if="isExternalLink(record as ResourceDTO)"
                      class="shrink-0"
                      color="cyan"
                    >
                      外链
                    </Tag>
                  </div>
                </Tooltip>
              </template>

              <template v-if="column.key === 'permission'">
                <Tooltip :title="record.permission">
                  <span class="truncate">{{ record.permission ?? '-' }}</span>
                </Tooltip>
              </template>

              <template v-if="column.key === 'priority'">
                <span>{{ record.priority ?? '-' }}</span>
              </template>

              <template v-if="column.key === 'operation'">
                <Space>
                  <Button size="small" type="link" @click="openDetail(record as ResourceDTO)">详情</Button>
                  <Dropdown>
                    <Button size="small" type="link">更多</Button>
                    <template #overlay>
                      <Menu>
                        <Menu.Item key="edit" @click="openEdit(record as ResourceDTO)">修改</Menu.Item>
                        <Menu.Item
                          v-if="(record as ResourceDTO).resourceType !== 'F'"
                          key="addChild"
                          @click="openAddChild(record as ResourceDTO)"
                        >
                          新增下级
                        </Menu.Item>
                      </Menu>
                    </template>
                  </Dropdown>
                </Space>
              </template>
            </template>
          </Table>
        </TableCard>
      </Col>
    </Row>
  </div>

  <!-- 详情抽屉 -->
  <Drawer
    v-model:open="detailVisible"
    placement="right"
    title="资源详情"
    width="560px"
  >
    <ResourceDetail :id="detailId" />
    <template #footer>
      <Space>
        <Button @click="detailVisible = false">关闭</Button>
        <Button type="primary" @click="goEditFromDetail">修改</Button>
      </Space>
    </template>
  </Drawer>

  <ResourceUpsert
    v-model:visible="upsertVisible"
    :app-id="selectedAppId"
    :id="upsertId"
    :preset-parent-id="upsertParentId"
    :preset-resource-type="upsertType"
    :tree-data="parentTreeData"
    @cancel="upsertVisible = false"
    @success="refreshAll(); upsertVisible = false"
  />
</template>

<style scoped>
.resource-dir-tree {
  overflow-y: auto;
}
.resource-dir-tree :deep(.ant-tree-title) {
  flex: 1;
  min-width: 0;
}
/* 左侧目录树的编辑按钮常驻显示，避免仅 hover 可见导致被忽略 */
.resource-dir-tree :deep(.dir-actions) {
  opacity: 1;
  transition: opacity 0.2s;
}
.resource-dir-tree :deep(.ant-tree-treenode:hover .dir-actions),
.resource-dir-tree :deep(.ant-tree-treenode-selected .dir-actions) {
  opacity: 1;
}
</style>
