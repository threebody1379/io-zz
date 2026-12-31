<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  RegionStatus,
  RegionTreeNodeDTO,
  RegionUpsertParams,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin, TreeSelect } from 'ant-design-vue';

import {
  getRegionDetailApi,
  getRegionStatusOptions,
  getRegionTreeApi,
  upsertRegionApi,
} from '#/api';

/** antd TreeSelect 节点结构（label/value/children） */
interface RegionTreeOption {
  children?: RegionTreeOption[];
  title: string;
  value: number;
}

/** 编辑时的区域 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

/** 空值处理：空字符串统一转为 undefined */
const trimText = (value?: string) => value?.trim() || undefined;

const editFormRef = ref();
const editForm = reactive<{
  code?: string;
  /** 层级（根据父级自动推算，提交时一并上报） */
  level?: number;
  lng?: string;
  lat?: string;
  id?: number;
  name?: string;
  parentId?: number;
  status?: RegionStatus;
}>({
  code: '',
  name: '',
  parentId: undefined,
  level: 1,
  lng: '',
  lat: '',
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入区域编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入区域名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 状态/下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);

/** 父级树形选项（来自 /region/tree，编辑时排除自身避免循环） */
const parentTreeOptions = ref<RegionTreeOption[]>([]);

/** 父级 ID → 层级映射，用于选父级时自动推算 level */
const parentLevelMap = ref<Record<number, number>>({});

/** 将后端树转为 antd TreeSelect 结构，并排除指定节点（避免选自己为父级） */
function buildParentOptions(
  nodes?: RegionTreeNodeDTO[],
  excludeId?: number,
): RegionTreeOption[] {
  if (!nodes) {
    return [];
  }
  return nodes
    .filter((node) => node.id !== excludeId)
    .map((node) => ({
      title: node.name ?? String(node.id),
      value: node.id as number,
      children: buildParentOptions(node.children, excludeId),
    }));
}

/** 扁平化收集父级层级 */
function flattenLevels(nodes?: RegionTreeNodeDTO[], map: Record<number, number> = {}) {
  (nodes ?? []).forEach((node) => {
    if (node.id !== undefined) {
      map[node.id] = node.level ?? 0;
    }
    flattenLevels(node.children, map);
  });
  return map;
}

/** 父级变化 → 自动推算层级：顶级为 1，子级为父级层级 +1 */
watch(
  () => editForm.parentId,
  (parentId) => {
    if (parentId === undefined || parentId === null) {
      editForm.level = 1;
    } else {
      const parentLevel = parentLevelMap.value[parentId];
      editForm.level = (parentLevel ?? 0) + 1;
    }
  },
);

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    // 重置为新增默认值
    editForm.id = undefined;
    editForm.code = '';
    editForm.name = '';
    editForm.parentId = undefined;
    editForm.level = 1;
    editForm.lng = '';
    editForm.lat = '';
    editForm.status = 'ENABLE';

    const excludeId = isEdit.value ? (id as number) : undefined;
    try {
      const tree = await getRegionTreeApi({}).catch(() => []);
      parentTreeOptions.value = buildParentOptions(tree, excludeId);
      parentLevelMap.value = flattenLevels(tree);
    } catch {
      parentTreeOptions.value = [];
      parentLevelMap.value = {};
    }

    // 新增模式无需回填
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getRegionDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code ?? '';
      editForm.name = detail.name ?? '';
      editForm.parentId = detail.parentId;
      editForm.level = detail.level;
      editForm.lng = detail.lng ?? '';
      editForm.lat = detail.lat ?? '';
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('行政区划详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getRegionStatusOptions().then((options) => {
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
    // 审计字段一律不传（由后端从登录上下文注入）
    const params: RegionUpsertParams = {
      code: trimText(editForm.code) ?? '',
      name: trimText(editForm.name) ?? '',
      parentId: editForm.parentId,
      level: editForm.level,
      lng: trimText(editForm.lng) ?? '',
      lat: trimText(editForm.lat) ?? '',
      status: editForm.status as RegionStatus,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    }
    await upsertRegionApi(params);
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
    <!-- 功能说明 -->
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="行政区划说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>行政区划按租户隔离，各租户独立维护自己的省/市/区县，可自行添加镇/街道。</li>
          <li>行政区划为树形结构：通过「父级区域」关联上级，不选择表示顶级区域。</li>
          <li>层级（level）根据所选父级自动推算（顶级为 1，子级为父级层级 +1），保存时一并上报。</li>
          <li>区域编码（code）在租户内唯一，创建后不可修改；标准区划沿用国家标准行政区划代码。</li>
          <li>经度 / 纬度用于空间检索，按需填写；地理哈希（geoHash）由后端自动计算，无需填写。</li>
          <li>启停状态由管理端显式维护，禁用父级时不会自动级联禁用子级。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item label="区域编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="如 330100"
        />
      </Form.Item>
      <Form.Item label="区域名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 杭州市" />
      </Form.Item>
      <Form.Item label="父级区域" name="parentId">
        <TreeSelect
          v-model:value="editForm.parentId"
          :allow-clear="true"
          :tree-data="parentTreeOptions"
          placeholder="不选择表示顶级区域"
        />
      </Form.Item>
      <Form.Item label="层级" name="level">
        <InputNumber
          v-model:value="editForm.level"
          :disabled="true"
          :min="1"
          class="w-full"
          placeholder="根据父级自动推算"
        />
      </Form.Item>
      <Form.Item label="经度" name="lng">
        <Input v-model:value="editForm.lng" placeholder="如 120.15" />
      </Form.Item>
      <Form.Item label="纬度" name="lat">
        <Input v-model:value="editForm.lat" placeholder="如 30.27" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
