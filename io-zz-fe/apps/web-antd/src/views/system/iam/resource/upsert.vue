<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { TreeSelectProps } from 'ant-design-vue/es/tree-select';

import type {
  EnableStatus,
  ResourceDTO,
  ResourceType,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { IconPicker } from '@vben/common-ui';
import { IconifyIcon } from '@vben/icons';

import {
  Button,
  Drawer,
  Form,
  Input,
  InputNumber,
  message,
  Radio,
  Select,
  Space,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getResourceDetailApi,
  getResourceStatusOptions,
  getResourceTypeOptions,
  upsertResourceApi,
} from '#/api';

const props = defineProps<{
  /** 当前所属应用 ID（页面锁定，不可修改） */
  appId?: number;
  /** 编辑时的资源 ID，不传表示新增 */
  id?: number;
  /** 新增时预设的上级资源 ID */
  presetParentId?: number;
  /** 新增时预设的资源类型 */
  presetResourceType?: ResourceType;
  /** 同应用完整资源树，用于上级选择 */
  treeData?: ResourceDTO[];
}>();

const emit = defineEmits<{
  cancel: [];
  success: [];
}>();

const visible = defineModel<boolean>('visible', { default: false });

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 历史图标别名 → lucide 图标名（兼容旧数据无前缀写法） */
const ICON_ALIASES: Record<string, string> = {
  client: 'monitor',
  folder: 'folder',
  home: 'house',
  lock: 'lock',
  menu: 'menu',
  org: 'building-2',
  post: 'briefcase',
  role: 'shield',
  setting: 'settings',
  user: 'users',
};

/** 统一为 iconify 全名（lucide:xxx），供图标下拉选择器使用 */
function normalizeIcon(icon?: string): string {
  if (!icon) {
    return '';
  }
  if (icon.includes(':')) {
    return icon;
  }
  return `lucide:${ICON_ALIASES[icon] ?? icon}`;
}

const editFormRef = ref();
const editForm = reactive<{
  appId?: number;
  icon?: string;
  id?: number;
  name: string;
  parentId?: number;
  path?: string;
  permission?: string;
  priority?: number;
  resourceType?: ResourceType;
  status?: EnableStatus;
}>({
  appId: undefined,
  icon: undefined,
  id: undefined,
  name: '',
  parentId: undefined,
  path: undefined,
  permission: undefined,
  priority: 1,
  resourceType: undefined,
  status: 'ENABLE',
});

/** 外链特性值（对应后端 Resource.Feature.EXTERNAL_LINK） */
const EXTERNAL_LINK = 'EXTERNAL_LINK';

/** 外链单选项 */
const externalLink = ref(false);

/** 勾选外链时无需权限标识，同步清空已填内容 */
watch(externalLink, (val) => {
  if (val) {
    editForm.permission = undefined;
  }
});

/**
 * 路由地址 → 权限标识：将分隔符 / 转为 :（如 /system/infra → system:infra）
 */
function pathToPermission(path?: string): string | undefined {
  const segments = path?.trim().split('/').filter(Boolean) ?? [];
  return segments.length ? segments.join(':') : undefined;
}

/**
 * 新增菜单/按钮时：填写路由地址后自动带出权限标识（/ 转 :）
 * @description 仅在新增模式、且权限标识字段可见（非目录、非外链）时生效；
 * 编辑模式不覆盖已有权限标识
 */
watch(
  [() => editForm.path, () => editForm.resourceType],
  ([path]) => {
    if (isEdit.value || externalLink.value || editForm.resourceType === 'M') {
      return;
    }
    const permission = pathToPermission(path);
    if (permission) {
      editForm.permission = permission;
    }
  },
);

/** 路由参数：键值对形式（对应后端 params Map） */
interface QueryParamItem {
  key: string;
  value: string;
}

const queryParams = ref<QueryParamItem[]>([]);

/** 将后端 params Map（如 { id: '1', type: '2' }）解析为键值对列表 */
function parseParams(params?: null | Record<string, unknown>): QueryParamItem[] {
  if (!params) {
    return [];
  }
  return Object.entries(params)
    .filter(([key]) => key)
    .map(([key, value]) => ({ key, value: String(value ?? '') }));
}

/** 将键值对列表构建为 params Map（空值参数值保留为空串） */
function buildParams(items: QueryParamItem[]): Record<string, string> | undefined {
  const result: Record<string, string> = {};
  for (const item of items) {
    const key = item.key.trim();
    if (key) {
      result[key] = item.value.trim();
    }
  }
  return Object.keys(result).length ? result : undefined;
}

function addQueryParam() {
  queryParams.value.push({ key: '', value: '' });
}

function removeQueryParam(index: number) {
  queryParams.value.splice(index, 1);
}

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.parentId = props.presetParentId;
  editForm.appId = props.appId;
  editForm.priority = 1;
  editForm.icon = '';
  editForm.path = undefined;
  editForm.permission = undefined;
  editForm.resourceType = props.presetResourceType ?? 'M';
  editForm.status = 'ENABLE';
  externalLink.value = false;
  queryParams.value = [];
}

/**
 * 在资源树中查找与指定 path 完全相同的节点（排除当前编辑节点自身）
 * @description 动态路由以资源 path 作为 vue-router 路径注册（见 api/system/menu.ts），
 * 同应用内任何两个 M/C 节点 path 重复都会造成路由互相覆盖，
 * 侧边菜单的展开/高亮（按 path 匹配）随之错乱，故需全局唯一
 */
function findPathOwner(
  nodes: ResourceDTO[],
  path: string,
  excludeId?: number,
): ResourceDTO | undefined {
  for (const node of nodes) {
    if (node.id !== excludeId && node.path === path) {
      return node;
    }
    if (node.children?.length) {
      const hit = findPathOwner(node.children, path, excludeId);
      if (hit) {
        return hit;
      }
    }
  }
  return undefined;
}

/**
 * 路由地址校验：非空时须在应用内唯一（目录/菜单共用同一地址池），避免菜单错乱
 */
async function validatePathUnique(
  _rule: RuleObject,
  value?: string,
): Promise<void> {
  const path = value?.trim();
  if (!path) {
    return;
  }
  const conflict = findPathOwner(props.treeData ?? [], path, editForm.id);
  if (conflict) {
    throw new Error(`路由地址与【${conflict.name}】重复，请修改后再保存`);
  }
}

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ message: '请输入资源名称', required: true, trigger: 'blur' }],
  resourceType: [
    { message: '请选择资源类型', required: true, trigger: 'change' },
  ],
  path: [{ validator: validatePathUnique, trigger: 'blur' }],
};

const drawerTitle = computed(() => {
  const typeName = typeText(editForm.resourceType);
  return isEdit.value ? `修改${typeName}` : `新增${typeName}`;
});

function typeText(type?: ResourceType) {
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
      return '资源';
    }
  }
}

/**
 * 过滤掉当前编辑节点及其后代，避免把自身选为上级造成环路
 */
function filterSelfAndChildren(
  nodes: ResourceDTO[],
  selfId?: number,
): ResourceDTO[] {
  if (!selfId) {
    return nodes;
  }
  return nodes
    .filter((node) => node.id !== selfId)
    .map((node) => ({
      ...node,
      children: node.children?.length
        ? filterSelfAndChildren(node.children, selfId)
        : undefined,
    }));
}

const parentTreeOptions = computed<TreeSelectProps['treeData']>(() => {
  const raw = props.treeData ?? [];
  const filtered = isEdit.value
    ? filterSelfAndChildren(raw, editForm.id)
    : raw;
  return convertToTreeSelect(filtered);
});

function convertToTreeSelect(nodes: ResourceDTO[]): NonNullable<TreeSelectProps['treeData']> {
  return nodes.map((node) => ({
    children: node.children?.length ? convertToTreeSelect(node.children) : undefined,
    title: `${node.name}（${typeText(node.resourceType)}）`,
    value: node.id,
  }));
}

async function loadDetail(id: number) {
  loading.value = true;
  try {
    const detail = await getResourceDetailApi(id);
    editForm.id = detail.id;
    editForm.name = detail.name;
    editForm.parentId = detail.parentId ?? undefined;
    editForm.appId = detail.appId ?? props.appId;
    editForm.priority = detail.priority ?? 1;
    editForm.icon = normalizeIcon(detail.icon);
    editForm.path = detail.path;
    externalLink.value = detail.features?.includes(EXTERNAL_LINK) ?? false;
    queryParams.value = parseParams(detail.params);
    editForm.permission = detail.permission;
    editForm.resourceType = detail.resourceType;
    editForm.status = detail.status ?? 'ENABLE';
  } catch {
    message.error('资源详情加载失败');
  } finally {
    loading.value = false;
  }
}

watch(
  () => props.id,
  (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (isEdit.value && id) {
      loadDetail(id);
    }
  },
  { immediate: true },
);

watch(visible, (open) => {
  if (open) {
    resetForm();
    if (isEdit.value && props.id) {
      loadDetail(props.id);
    }
  }
});

getResourceTypeOptions().then((options) => {
  typeOptions.value = options;
});
getResourceStatusOptions().then((options) => {
  statusOptions.value = options;
});

async function handleSave() {
  try {
    await editFormRef.value?.validate();
  } catch {
    return;
  }

  saving.value = true;
  try {
    await upsertResourceApi({
      appId: editForm.appId ?? props.appId,
      icon: editForm.icon?.trim() || undefined,
      id: editForm.id,
      name: editForm.name,
      parentId: editForm.parentId,
      path: editForm.path?.trim() || undefined,
      params: buildParams(queryParams.value),
      enabledFeatures: externalLink.value ? [EXTERNAL_LINK] : undefined,
      disabledFeatures: externalLink.value ? undefined : [EXTERNAL_LINK],
      permission: editForm.permission,
      priority: editForm.priority,
      resourceType: editForm.resourceType as ResourceType,
      status: editForm.status,
    });
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
  } catch {
    message.error(isEdit.value ? '修改失败' : '新增失败');
  } finally {
    saving.value = false;
  }
}

function handleCancel() {
  emit('cancel');
}
</script>

<template>
  <Drawer
    v-model:open="visible"
    :title="drawerTitle"
    placement="right"
    width="620px"
    @close="handleCancel"
  >
    <Spin :spinning="loading">
      <Form
        ref="editFormRef"
        :label-col="{ span: 5 }"
        :model="editForm"
        :rules="editRules"
        :wrapper-col="{ span: 19 }"
      >
        <Form.Item label="资源名称" name="name">
          <Input v-model:value="editForm.name" placeholder="请输入资源名称" />
        </Form.Item>

        <Form.Item label="资源类型" name="resourceType">
          <Select
            v-model:value="editForm.resourceType"
            :disabled="isEdit"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
            placeholder="请选择资源类型"
          />
        </Form.Item>

        <Form.Item
          :extra="isEdit ? '状态变更将触发级联：禁用会级联禁用其全部下级，启用会级联启用其全部上级' : undefined"
          label="状态"
          name="status"
        >
          <Select
            v-model:value="editForm.status"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
            placeholder="请选择状态"
          />
        </Form.Item>

        <Form.Item label="上级资源" name="parentId">
          <TreeSelect
            v-model:value="editForm.parentId"
            :allow-clear="true"
            :dropdown-style="{ maxHeight: '400px', overflow: 'auto' }"
            :placeholder="editForm.resourceType === 'M' ? '不选表示顶级目录' : '请选择上级资源'"
            :tree-data="parentTreeOptions"
            show-search
            tree-default-expand-all
            tree-node-filter-prop="title"
          />
        </Form.Item>

        <Form.Item label="排序" name="priority">
          <InputNumber
            v-model:value="editForm.priority"
            :min="0"
            placeholder="请输入排序值"
            style="width: 100%"
          />
        </Form.Item>

        <Form.Item label="图标" name="icon">
          <IconPicker v-model="editForm.icon" class="w-full" prefix="lucide" />
        </Form.Item>

        <Form.Item
          v-if="editForm.resourceType !== 'F'"
          :extra="'路由地址以 / 开头，需在应用内全局唯一（目录与菜单共用地址池）；重复会导致侧边菜单无法正确展开/收拢'"
          label="路由地址"
          name="path"
        >
          <Input
            v-model:value="editForm.path"
            :placeholder="editForm.resourceType === 'M' ? '请输入目录路由地址，如 /system' : '请输入路由地址，如 /system/iam/account'"
          />
        </Form.Item>

        <Form.Item
          v-if="editForm.resourceType === 'C'"
          :extra="externalLink ? '外链菜单的路由地址请填写完整外部地址，如 https://www.example.com' : undefined"
          label="是否外链"
        >
          <Radio.Group
            v-model:value="externalLink"
            :options="[
              { label: '否', value: false },
              { label: '是', value: true },
            ]"
            option-type="button"
          />
        </Form.Item>

        <Form.Item
          v-if="editForm.resourceType === 'C'"
          label="路由参数"
        >
          <div class="flex w-full flex-col gap-2">
            <div
              v-for="(item, index) in queryParams"
              :key="index"
              class="flex items-center gap-2"
            >
              <div class="w-1/4 shrink-0">
                <Input v-model:value="item.key" placeholder="参数名" />
              </div>
              <span class="shrink-0 text-muted-foreground">=</span>
              <div class="min-w-0 flex-1">
                <Input v-model:value="item.value" placeholder="参数值，如 1" />
              </div>
              <Button
                class="shrink-0"
                danger
                size="small"
                type="text"
                @click="removeQueryParam(index)"
              >
                <template #icon>
                  <IconifyIcon icon="lucide:trash-2" class="text-sm" />
                </template>
              </Button>
            </div>
            <Button size="small" type="dashed" @click="addQueryParam">
              <template #icon>
                <IconifyIcon icon="lucide:plus" class="text-sm" />
              </template>
              添加参数
            </Button>
          </div>
        </Form.Item>

        <Form.Item
          v-if="editForm.resourceType !== 'M' && !externalLink"
          label="权限标识"
          name="permission"
        >
          <Input
            v-model:value="editForm.permission"
            placeholder="请输入权限标识，如 system:user:list"
          />
        </Form.Item>
      </Form>
    </Spin>

    <template #footer>
      <Space>
        <Button @click="handleCancel">取消</Button>
        <Button :loading="saving" type="primary" @click="handleSave">保存</Button>
      </Space>
    </template>
  </Drawer>
</template>
