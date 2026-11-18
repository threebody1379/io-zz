<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MaterialAttrDTO,
  MaterialCategoryTreeNode,
  MaterialCategoryUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getMaterialAttrListApi,
  getMaterialCategoryDetailApi,
  getMaterialCategoryStatusOptions,
  getMaterialCategoryTreeApi,
  upsertMaterialCategoryApi,
} from '#/api';

/** 编辑时的分类 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
  /** 新增下级分类时预设的父分类 ID（新增顶级分类时不传） */
  presetParentId?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 属性绑定行（attrId 为空表示尚未选择，提交时忽略） */
interface AttrBindingRow {
  /** 绑定行 ID：编辑时透传，新增不传 */
  id?: number;
  /** 属性定义 ID */
  attrId?: number;
  /** 覆盖必填：undefined/null 表示继承属性定义，true 必填，false 非必填 */
  isRequired?: boolean | null;
}

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  code?: string;
  id?: number;
  name: string;
  parentId?: number;
  priority?: number;
  status?: EnableStatus;
}>({
  name: '',
  code: undefined,
  parentId: undefined,
  priority: 0,
  status: 'ENABLE',
});

/** 属性绑定行 */
const bindings = ref<AttrBindingRow[]>([]);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 状态下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);
/** 全部扩展属性定义（绑定候选） */
const attrList = ref<MaterialAttrDTO[]>([]);
/** 分类树（上级分类候选） */
const categoryTree = ref<MaterialCategoryTreeNode[]>([]);
const treeLoading = ref(false);

/** 树形下拉数据结构 */
interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

/** 分类树 → TreeSelect 数据结构（禁用分类不可选，避免后端拒绝） */
function toTreeSelectData(nodes: MaterialCategoryTreeNode[]): TreeSelectData[] {
  return nodes.map((node) => {
    const children = toTreeSelectData(node.children ?? []);
    return {
      children: children.length > 0 ? children : undefined,
      disabled: node.status === 'DISABLE',
      title: node.name,
      value: node.id,
    };
  });
}

/** 上级分类候选（全量分类树；编辑时排除自身及其子树，避免自引用） */
const parentTreeData = computed<TreeSelectData[]>(() => {
  const excludeId = editForm.id;
  const filter = (
    nodes: MaterialCategoryTreeNode[],
  ): MaterialCategoryTreeNode[] => {
    return nodes
      .filter((node) => node.id !== excludeId)
      .map((node) => ({ ...node, children: filter(node.children ?? []) }));
  };
  return toTreeSelectData(filter(categoryTree.value));
});

/** 属性 ID → 属性定义 */
const attrMap = computed(() => {
  const map = new Map<number, MaterialAttrDTO>();
  attrList.value.forEach((item) => map.set(item.id, item));
  return map;
});

/** 已选择的属性 ID（用于排除重复绑定） */
const selectedAttrIds = computed(
  () =>
    new Set(
      bindings.value
        .map((row) => row.attrId)
        .filter((id): id is number => typeof id === 'number'),
    ),
);

/** 属性下拉选项（启用属性 + 已绑定属性；已被其它行选中的禁用） */
function attrOptions(currentAttrId?: number) {
  return attrList.value.map((item) => ({
    disabled:
      item.status === 'DISABLE' ||
      (selectedAttrIds.value.has(item.id) && item.id !== currentAttrId),
    label: `${item.name}（${item.code || '-'}）`,
    value: item.id,
  }));
}

/** 必填覆盖选项 */
const requiredOverrideOptions = [
  { label: '继承属性设置', value: 'INHERIT' },
  { label: '必填', value: 'REQUIRED' },
  { label: '非必填', value: 'OPTIONAL' },
];

/** 必填覆盖 → 选项值 */
function requiredOverrideOf(isRequired?: boolean | null) {
  if (isRequired === true) return 'REQUIRED';
  if (isRequired === false) return 'OPTIONAL';
  return 'INHERIT';
}

/** 选项值 → 必填覆盖 */
function requiredValueOf(value: string) {
  if (value === 'REQUIRED') return true;
  if (value === 'OPTIONAL') return false;
  return null;
}

/** 更新某绑定行的必填覆盖设置 */
function setRequiredOverride(row: AttrBindingRow, value: unknown) {
  row.isRequired = requiredValueOf(String(value ?? 'INHERIT'));
}

/** 新增绑定行 */
function addBinding() {
  bindings.value.push({ attrId: undefined, isRequired: null });
}

/** 移除绑定行 */
function removeBinding(index: number) {
  bindings.value.splice(index, 1);
}

/** 加载分类树（上级分类候选） */
async function loadCategoryTree() {
  treeLoading.value = true;
  try {
    categoryTree.value = await getMaterialCategoryTreeApi({ limitSize: 2000 });
  } catch {
    categoryTree.value = [];
  } finally {
    treeLoading.value = false;
  }
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.parentId = undefined;
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  bindings.value = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 候选数据并发加载：任一失败不影响主流程
    await Promise.all([
      loadCategoryTree(),
      getMaterialAttrListApi({ limitSize: 1000 })
        .then((list) => {
          attrList.value = list;
        })
        .catch(() => {
          attrList.value = [];
        }),
    ]);
    if (isEdit.value) {
      loading.value = true;
      try {
        const detail = await getMaterialCategoryDetailApi(id as number, {
          needAttrs: true,
        });
        editForm.id = detail.id;
        editForm.name = detail.name;
        editForm.code = detail.code || undefined;
        editForm.parentId = detail.parentId ?? undefined;
        editForm.priority = detail.priority ?? 0;
        editForm.status = detail.status ?? 'ENABLE';
        bindings.value = (detail.attrs ?? []).map((item) => ({
          id: item.id,
          attrId: item.attrId,
          isRequired: item.isRequired ?? null,
        }));
      } catch {
        message.error('物料分类详情加载失败');
      } finally {
        loading.value = false;
      }
    } else if (props.presetParentId !== undefined) {
      editForm.parentId = props.presetParentId;
    }
  },
  { immediate: true },
);

getMaterialCategoryStatusOptions().then((options) => {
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
  // 绑定行必须选属性，且不得重复
  const rows = bindings.value.filter(
    (row): row is AttrBindingRow & { attrId: number } =>
      typeof row.attrId === 'number',
  );
  const attrIds = rows.map((row) => row.attrId);
  if (new Set(attrIds).size !== attrIds.length) {
    message.warning('同一分类不能重复绑定同一个属性');
    return false;
  }

  saving.value = true;
  try {
    const params: MaterialCategoryUpsertParams = {
      name: editForm.name.trim(),
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      // 绑定关系全量覆盖：传空数组即清空
      attrs: rows.map((row, index) => ({
        ...(row.id ? { id: row.id } : {}),
        attrId: row.attrId,
        isRequired: row.isRequired ?? null,
        priority: index * 10,
      })),
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else {
      if (editForm.code?.trim()) {
        // 编码：仅新增且用户填写时透传（后端亦会自动生成）
        params.code = editForm.code.trim();
      }
      // 上级分类：仅新增可传（创建后不可修改）
      if (editForm.parentId !== undefined) {
        params.parentId = editForm.parentId;
      }
    }
    await upsertMaterialCategoryApi(params);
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
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="物料分类说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>分类编码创建后不可修改，留空由系统按 MD_MATERIAL_CATEGORY 场景生成。</li>
          <li>上级分类创建后不可修改，需要调整层级请新增分类后搬迁数据。</li>
          <li>未绑定任何分类的属性为全局属性；绑定后只在本分类及子树生效。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="分类名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入分类名称" />
      </Form.Item>
      <Form.Item label="分类编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="上级分类" name="parentId">
        <TreeSelect
          v-model:value="editForm.parentId"
          allow-clear
          :disabled="isEdit"
          :loading="treeLoading"
          :not-found-content="treeLoading ? undefined : '未找到匹配的分类'"
          :tree-data="parentTreeData"
          placeholder="不选择则为顶级分类"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          class="w-full"
          :min="0"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </Form>

    <div class="mt-2 border-t border-dashed border-border pt-4">
      <div class="mb-2 flex items-center justify-between">
        <span class="text-sm font-semibold">绑定属性</span>
        <Button size="small" type="dashed" @click="addBinding">+ 添加属性</Button>
      </div>
      <div
        v-if="!bindings.length"
        class="rounded border border-dashed border-border px-3 py-2 text-xs text-muted-foreground"
      >
        未绑定属性：该分类下仅可使用全局属性（未被任何分类绑定的属性）。
      </div>
      <div v-else class="space-y-2">
        <div
          v-for="(row, index) in bindings"
          :key="row.id ?? `new-${index}`"
          class="flex flex-wrap items-center gap-2"
        >
          <Select
            v-model:value="row.attrId"
            class="min-w-56 flex-1"
            :options="attrOptions(row.attrId)"
            placeholder="请选择扩展属性"
            show-search
            option-filter-prop="label"
          />
          <Select
            :value="requiredOverrideOf(row.isRequired)"
            class="w-40"
            :options="requiredOverrideOptions"
            @update:value="(value: any) => setRequiredOverride(row, value)"
          />
          <Button danger size="small" @click="removeBinding(index)">删除</Button>
        </div>
      </div>
      <div
        v-if="attrMap.size === 0"
        class="mt-2 text-xs text-muted-foreground"
      >
        暂无可绑定的扩展属性，请先在「扩展属性」页面维护属性定义。
      </div>
    </div>
  </Spin>
</template>
