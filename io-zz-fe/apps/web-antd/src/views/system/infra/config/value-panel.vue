<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ConfigType,
  ConfigValueStatus,
  ConfigValueTreeNodeDTO,
  ConfigValueType,
  WebOption,
} from '#/api';

import { computed, onMounted, ref, watch } from 'vue';

import { Button, Drawer, message, Space, Table, Tag } from 'ant-design-vue';

import {
  getConfigValueListApi,
  getConfigValueStatusOptions,
  getConfigValueTreeApi,
  getConfigValueTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import ConfigValueUpsert from './value-upsert.vue';

const props = defineProps<{
  /** 所属配置 id */
  configId: number;
  /** 服务名称（仅展示） */
  servername?: string;
  /** 配置结构类型：LIST 平铺查询全部配置项；TREE 先查顶级(rootOnly)，点击行再按 rootId 加载子树 */
  type: ConfigType;
}>();

const emit = defineEmits<{
  /** 配置项发生新增/修改（所属配置水位 +1，通知父级刷新配置列表） */
  valueChanged: [];
}>();

/** 加载中的表格状态 */
const loading = ref(false);
/** 正在加载子级的节点 id（用于行/按钮 loading 态与防抖） */
const treeLoadingId = ref<number>();
/** 表格数据：LIST 为平铺全量配置项；TREE 为顶级配置项（rootOnly），子级懒加载挂载到 children */
const records = ref<ConfigValueTreeNodeDTO[]>([]);
/** TREE 模式受控展开的节点 id 集合 */
const expandedKeys = ref<number[]>([]);

/** 已加载过子树（含确认无子级）的节点 id，避免重复请求 */
const loadedIds = new Set<number>();

const statusOptions = ref<WebOption[]>([]);
const valueTypeOptions = ref<WebOption[]>([]);

/** 配置项新增/编辑抽屉状态 */
const upsertOpen = ref(false);
/** 当前编辑的配置项行（undefined 表示新增） */
const upsertRecord = ref<ConfigValueTreeNodeDTO>();
/** 新增时的默认父级 id（「新增子级」入口传入；undefined/0 表示顶级） */
const upsertParentId = ref<number>();
const upsertRef = ref<InstanceType<typeof ConfigValueUpsert>>();

const upsertTitle = computed(() => (upsertRecord.value ? '编辑配置项' : '新增配置项'));

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusText(status?: ConfigValueStatus) {
  return optionText(statusOptions.value, status);
}

function valueTypeText(valueType?: ConfigValueType) {
  return optionText(valueTypeOptions.value, valueType);
}

function statusColor(status?: ConfigValueStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function valueTypeColor(valueType?: ConfigValueType) {
  return valueType === 'JSON_OBJECT'
    ? 'geekblue'
    : valueType === 'JSON_ARRAY'
      ? 'purple'
      : 'default';
}

/** 基础列定义（操作列宽度随结构类型变化，见下方 computed） */
const baseColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '配置项编码', width: 200 },
  { dataIndex: 'value', key: 'value', title: '配置内容', width: 220, ellipsis: true },
  { dataIndex: 'valueType', key: 'valueType', title: '值类型', width: 90 },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 80 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 160 },
  { dataIndex: 'remark', key: 'remark', title: '备注', width: 160, ellipsis: true },
];

/** 列定义：TREE 模式操作列容纳「加载/展开/新增子级/编辑」，LIST 仅编辑 */
const columns = computed<TableColumnsType>(() => [
  ...baseColumns,
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: props.type === 'TREE' ? 240 : 100,
  },
]);

/** 表格横向总宽（滚动阈值，列宽总和 + 缓冲） */
const tableScrollX = props.type === 'TREE' ? 1350 : 1220;

/** 节点是否已展开（供操作按钮文案/行为判断） */
function isExpanded(node: ConfigValueTreeNodeDTO) {
  return node.id !== undefined && expandedKeys.value.includes(node.id);
}

/** 树形行操作按钮文案：已展开→收起；子树在内存→展开；未加载→加载子级 */
function treeActionText(node: ConfigValueTreeNodeDTO) {
  return node.children?.length ? (isExpanded(node) ? '收起' : '展开') : '加载子级';
}

/**
 * 点击节点（行或按钮）：
 * - 已展开 → 收起
 * - 子树已在内存 → 直接展开
 * - 未加载过 → 先按 rootId 调 tree 接口取回子树，再自动展开
 */
async function toggleChildren(node: ConfigValueTreeNodeDTO) {
  if (props.type !== 'TREE' || node.id === undefined) {
    return;
  }
  // 防抖：同一节点加载中重复点击
  if (treeLoadingId.value === node.id) {
    return;
  }
  const idx = expandedKeys.value.indexOf(node.id);
  if (idx >= 0) {
    expandedKeys.value.splice(idx, 1);
    return;
  }
  // 子树已在内存（tree 接口一次性返回整棵子树）：直接展开
  if (node.children?.length) {
    expandedKeys.value.push(node.id);
    return;
  }
  // 已确认无子级
  if (loadedIds.has(node.id)) {
    message.info('该节点下暂无子级配置项');
    return;
  }
  await loadChildren(node);
}

/** 按 rootId 加载该节点下整棵子树并挂载到 children */
async function loadChildren(node: ConfigValueTreeNodeDTO) {
  if (node.id === undefined) {
    return;
  }
  treeLoadingId.value = node.id;
  try {
    const subTree = await getConfigValueTreeApi({
      configId: props.configId,
      rootId: node.id,
    });
    loadedIds.add(node.id);
    const children = subTree ?? [];
    node.children = children.length ? children : undefined;
    if (children.length) {
      // 挂载成功后自动展开，呈现其子级
      expandedKeys.value.push(node.id);
    } else {
      message.info('该节点下暂无子级配置项');
    }
  } finally {
    treeLoadingId.value = undefined;
  }
}

/** 行点击（TREE 模式下等价于点「加载子级」） */
function handleRowClick(record: ConfigValueTreeNodeDTO) {
  toggleChildren(record);
}

/** 手动刷新当前配置项（重新加载根节点） */
function handleReload() {
  loadRoot();
}

/** 打开新增抽屉（顶部入口：无父级，新增顶级；树形也允许再选父级） */
function openCreate() {
  upsertRecord.value = undefined;
  upsertParentId.value = undefined;
  upsertOpen.value = true;
}

/** 打开新增抽屉并预设父级为当前行（树形「新增子级」） */
function openCreateChild(row: ConfigValueTreeNodeDTO) {
  upsertRecord.value = undefined;
  upsertParentId.value = row.id;
  upsertOpen.value = true;
}

/** 打开编辑抽屉（回填整行） */
function openEdit(row: ConfigValueTreeNodeDTO) {
  upsertRecord.value = row;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

/** 保存成功：关闭抽屉并重载当前配置项（懒加载缓存一并失效重建），同时通知父级刷新 */
function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadRoot();
  emit('valueChanged');
}

function handleUpsertCancel() {
  upsertOpen.value = false;
}

/** 加载顶级数据：LIST 全量；TREE 仅根节点（rootOnly=true），点击行再按 rootId 取子树 */
async function loadRoot() {
  loading.value = true;
  records.value = [];
  expandedKeys.value = [];
  loadedIds.clear();
  try {
    const isTree = props.type === 'TREE';
    let rows: ConfigValueTreeNodeDTO[] = (await getConfigValueListApi({
      configId: props.configId,
      // 树形配置先取顶级节点，后续点击再按 rootId 懒加载子树；列表配置直接全量返回
      rootOnly: isTree || undefined,
    })) as ConfigValueTreeNodeDTO[];
    if (isTree && !rows.length) {
      // 兼容后端实现差异：config_value.parent_id 为 NOT NULL DEFAULT 0（顶级存 0），
      // 而 rootOnly=true 后端走 IS NULL(parent_id) 查不到顶级；此时退化为整树加载
      // （tree 不传 rootId，默认从 parentId=0 的顶级开始构建，返回完整树）
      rows = (await getConfigValueTreeApi({ configId: props.configId })) ?? [];
    }
    records.value = rows;
  } finally {
    loading.value = false;
  }
}

watch(
  () => [props.configId, props.type],
  () => {
    loadRoot();
  },
  { immediate: true },
);

onMounted(() => {
  // 下拉字典走 web-options 缓存，内部含内置兜底，不会抛错
  getConfigValueStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getConfigValueTypeOptions().then((options) => {
    valueTypeOptions.value = options;
  });
});
</script>

<template>
  <div class="flex h-full flex-col">
    <!-- 顶部摘要 -->
    <div class="mb-3 flex flex-wrap items-center gap-2 text-sm">
      <span class="font-medium">{{ servername ?? '-' }}</span>
      <Tag :color="type === 'TREE' ? 'blue' : 'purple'">
        {{ type === 'TREE' ? '树形' : '列表' }}
      </Tag>
      <span class="ml-auto flex items-center gap-3">
        <span class="text-gray-400">
          <template v-if="type === 'TREE'">
            共 {{ records.length }} 个顶级配置项，点击行可加载其子级
          </template>
          <template v-else>共 {{ records.length }} 个配置项</template>
        </span>
        <Space size="small">
          <Button size="small" @click="handleReload">刷新</Button>
          <Button size="small" type="primary" @click="openCreate">新增配置项</Button>
        </Space>
      </span>
    </div>

    <!-- 配置项表格：TREE 为树形（children 懒加载），LIST 为平铺列表 -->
    <Table
      v-model:expanded-row-keys="expandedKeys"
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="false"
      :row-key="(row: ConfigValueTreeNodeDTO) => row.id"
      :row-class-name="() => (type === 'TREE' ? 'cursor-pointer' : '')"
      :scroll="{ x: tableScrollX }"
      size="middle"
      @row-click="handleRowClick"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'code'">
          {{ (record as ConfigValueTreeNodeDTO).code || '-' }}
        </template>
        <template v-if="column.key === 'value'">
          <span :title="(record as ConfigValueTreeNodeDTO).value || '-'">
            {{ (record as ConfigValueTreeNodeDTO).value || '-' }}
          </span>
        </template>
        <template v-if="column.key === 'valueType'">
          <Tag :color="valueTypeColor((record as ConfigValueTreeNodeDTO).valueType)">
            {{ valueTypeText((record as ConfigValueTreeNodeDTO).valueType) }}
          </Tag>
        </template>
        <template v-if="column.key === 'priority'">
          {{ (record as ConfigValueTreeNodeDTO).priority ?? '-' }}
        </template>
        <template v-if="column.key === 'status'">
          <Tag :color="statusColor((record as ConfigValueTreeNodeDTO).status)">
            {{ statusText((record as ConfigValueTreeNodeDTO).status) }}
          </Tag>
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime((record as ConfigValueTreeNodeDTO).createTime) }}
        </template>
        <template v-if="column.key === 'remark'">
          <span :title="(record as ConfigValueTreeNodeDTO).remark || '-'">
            {{ (record as ConfigValueTreeNodeDTO).remark || '-' }}
          </span>
        </template>
        <template v-if="column.key === 'operation'">
          <Space size="small">
            <template v-if="type === 'TREE'">
              <Button
                size="small"
                type="link"
                :loading="treeLoadingId === (record as ConfigValueTreeNodeDTO).id"
                @click.stop="toggleChildren(record as ConfigValueTreeNodeDTO)"
              >
                {{ treeActionText(record as ConfigValueTreeNodeDTO) }}
              </Button>
              <Button
                size="small"
                type="link"
                @click.stop="openCreateChild(record as ConfigValueTreeNodeDTO)"
              >
                新增子级
              </Button>
            </template>
            <Button
              size="small"
              type="link"
              @click.stop="openEdit(record as ConfigValueTreeNodeDTO)"
            >
              编辑
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <!-- 配置项新增/编辑抽屉 -->
    <Drawer v-model:open="upsertOpen" placement="right" :title="upsertTitle" width="640px">
      <ConfigValueUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :config-id="configId"
        :config-type="type"
        :default-parent-id="upsertParentId"
        :record="upsertRecord"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
