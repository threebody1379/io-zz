<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CategoryTreeNode,
  MdmOrgTreeNode,
  StartScope,
  TemplateFeature,
  TemplateStatus,
  TemplateUpsertParams,
  WebOption,
} from '#/api';

import type { PersonDTO } from '#/api/mdm/person';

import { computed, reactive, ref, watch } from 'vue';

import {
  Checkbox,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getCategoryTreeApi,
  getFormDetailApi,
  getFormListApi,
  getMdmOrgTreeApi,
  getStartScopeOptions,
  getTemplateDetailApi,
  getTemplateFeatureOptions,
  getTemplateStatusOptions,
  getPersonPageApi,
  upsertTemplateApi,
} from '#/api';

/** 编辑时的流程 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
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
  categoryId?: number;
  code?: string;
  dataScopeIds?: number[];
  description?: string;
  features: TemplateFeature[];
  formId?: number;
  icon?: string;
  id?: number;
  name: string;
  ownerPersonId?: number;
  ownerPersonName?: string;
  priority?: number;
  startScope?: StartScope;
  status?: TemplateStatus;
}>({
  categoryId: undefined,
  code: undefined,
  dataScopeIds: undefined,
  description: undefined,
  features: [],
  formId: undefined,
  icon: undefined,
  name: '',
  ownerPersonId: undefined,
  ownerPersonName: undefined,
  priority: 0,
  startScope: 'ALL',
  status: 'DRAFT',
});

/** 表单校验规则（自定义数据范围按 startScope 动态必填） */
const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => {
  const rules: Record<string, RuleObject | RuleObject[]> = {
    name: [{ required: true, message: '请输入流程名称', trigger: 'blur' }],
    categoryId: [{ required: true, message: '请选择流程分类', trigger: 'change' }],
    startScope: [{ required: true, message: '请选择可发起数据范围', trigger: 'change' }],
    status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  };
  if (isCustomScope.value) {
    rules.dataScopeIds = [
      {
        required: true,
        type: 'array',
        min: 1,
        message: '请选择自定义数据范围',
        trigger: 'change',
      },
    ];
  }
  return rules;
});

/** ---------- 字典 ---------- */
const statusOptions = ref<WebOption[]>([]);
const startScopeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** ---------- 流程分类（/tree 树形下拉） ---------- */
const categoryTree = ref<CategoryTreeNode[]>([]);
const categoryLoading = ref(false);

/** 树形下拉数据结构 */
interface TreeSelectData {
  children?: TreeSelectData[];
  title: string;
  value: number;
}

/** 分类树 → 树形下拉数据 */
const categoryTreeData = computed<TreeSelectData[]>(() => {
  const toData = (nodes: CategoryTreeNode[]): TreeSelectData[] =>
    nodes.map((node) => {
      const children = toData(node.children ?? []);
      return {
        children: children.length > 0 ? children : undefined,
        title: node.name,
        value: node.id,
      };
    });
  return toData(categoryTree.value);
});

/** 加载全量分类树（分类下拉候选） */
async function loadCategoryTree() {
  categoryLoading.value = true;
  try {
    categoryTree.value = await getCategoryTreeApi({ limitSize: 1000 });
  } finally {
    categoryLoading.value = false;
  }
}

/** ---------- 关联表单（远程搜索下拉） ---------- */
const formOptions = ref<{ label: string; value: number }[]>([]);

function formLabel(form: { code?: string; id: number; name?: string }) {
  return form.name || form.code || `#${form.id}`;
}

/** 远程搜索表单：仅可选「启用」状态的表单管理数据（合并已选项，避免回显标签丢失） */
async function fetchForms(keyword?: string) {
  const forms = await getFormListApi({
    limitSize: 50,
    status: 'ENABLED',
    ...(keyword ? { nameLike: keyword } : {}),
  });
  const merged = new Map(formOptions.value.map((item) => [item.value, item.label]));
  forms.forEach((form) => merged.set(form.id, formLabel(form)));
  formOptions.value = [...merged].map(([value, label]) => ({ label, value }));
}

/** 兜底：预加载失败或候选为空时，聚焦下拉再拉一次（不阻塞操作） */
function onFormFocus() {
  if (formOptions.value.length === 0) {
    fetchForms().catch(() => {});
  }
}

/** ---------- 用户（流程管理员 / 自定义用户范围，远程搜索） ---------- */
const userOptions = ref<{ label: string; value: number }[]>([]);
const userSearching = ref(false);

function userLabel(user: PersonDTO) {
  return user.name || `人员#${user.id}`;
}

/**
 * 远程搜索用户（合并已选项，保证编辑回显标签不丢失）
 * @param params.ids 按ID批量查询（回显已选用户）；params.keyword 按姓名 / 人员编码搜索
 */
async function fetchUsers(params: { ids?: number[]; keyword?: string }) {
  userSearching.value = true;
  try {
    const pageData = await getPersonPageApi({
      page: 1,
      pageSize: params.ids?.length ? 100 : 20,
      ...params,
    });
    const merged = new Map(
      userOptions.value.map((item) => [item.value, item.label]),
    );
    (pageData.records ?? []).forEach((user) =>
      merged.set(user.id, userLabel(user)),
    );
    userOptions.value = [...merged].map(([value, label]) => ({ label, value }));
  } finally {
    userSearching.value = false;
  }
}

/** 流程管理员变更：同步姓名（后端同时持久化 ownerPersonId/ownerPersonName）；清空时一并清空姓名 */
function handleOwnerChange(value: unknown) {
  if (value === null || value === undefined || value === '') {
    editForm.ownerPersonName = undefined;
    return;
  }
  const option = userOptions.value.find((item) => item.value === value);
  editForm.ownerPersonName = option?.label;
}

/** ---------- 自定义组织范围（/org/tree 树形多选） ---------- */
const orgTreeData = ref<TreeSelectData[]>([]);
const orgLoading = ref(false);

/** 组织树 → 树形下拉数据 */
function toOrgTreeData(nodes: MdmOrgTreeNode[]): TreeSelectData[] {
  return nodes.map((node) => {
    const children = toOrgTreeData(node.children ?? []);
    return {
      children: children.length > 0 ? children : undefined,
      title: node.name,
      value: node.id,
    };
  });
}

/** 懒加载组织树（仅 CUSTOM_ORG 时需要） */
async function loadOrgTree() {
  if (orgTreeData.value.length > 0 || orgLoading.value) {
    return;
  }
  orgLoading.value = true;
  try {
    const tree = await getMdmOrgTreeApi();
    orgTreeData.value = toOrgTreeData(tree);
  } finally {
    orgLoading.value = false;
  }
}

/** ---------- 数据范围 ---------- */
const isCustomOrg = computed(() => editForm.startScope === 'CUSTOM_ORG');
const isCustomUser = computed(() => editForm.startScope === 'CUSTOM_USER');
/** 是否自定义范围（需要选择 dataScopeIds） */
const isCustomScope = computed(() => isCustomOrg.value || isCustomUser.value);

watch(
  () => editForm.startScope,
  (scope) => {
    if (scope === 'CUSTOM_ORG') {
      loadOrgTree();
    } else {
      // 切回非自定义范围：清空自定义范围ID（后端同样会清理，避免脏数据）
      editForm.dataScopeIds = undefined;
    }
  },
);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.categoryId = undefined;
  editForm.code = undefined;
  editForm.name = '';
  editForm.description = undefined;
  editForm.icon = undefined;
  editForm.formId = undefined;
  editForm.ownerPersonId = undefined;
  editForm.ownerPersonName = undefined;
  editForm.startScope = 'ALL';
  editForm.dataScopeIds = undefined;
  editForm.priority = 0;
  editForm.status = 'DRAFT';
  editForm.features = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 分类候选 + 可关联表单（仅启用）在打开抽屉时预加载，失败不影响主流程，表单仍可填写
    await Promise.all([
      loadCategoryTree().catch(() => {}),
      fetchForms().catch(() => {}),
    ]);
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getTemplateDetailApi(id as number);
      editForm.id = detail.id;
      editForm.categoryId = detail.categoryId;
      editForm.code = detail.code ?? undefined;
      editForm.name = detail.name ?? '';
      editForm.description = detail.description ?? undefined;
      editForm.icon = detail.icon ?? undefined;
      editForm.formId = detail.formId ?? undefined;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'DRAFT';
      editForm.startScope = detail.startScope ?? 'ALL';
      editForm.dataScopeIds = detail.dataScopeIds ?? undefined;
      editForm.ownerPersonId = detail.ownerPersonId ?? undefined;
      editForm.ownerPersonName = detail.ownerPersonName ?? undefined;
      editForm.features = (detail.features ?? []) as TemplateFeature[];

      // 回显已选标签：关联表单 + 流程管理员 + 自定义用户范围
      const userTasks: Promise<void>[] = [];
      if (detail.formId) {
        // 预加载的启用表单可能未覆盖已选表单（如已停用），按 id 精确补齐
        if (!formOptions.value.some((item) => item.value === detail.formId)) {
          userTasks.push(
            getFormDetailApi(detail.formId as number).then((form) => {
              formOptions.value = [
                { label: formLabel(form), value: form.id },
                ...formOptions.value,
              ];
            }),
          );
        }
      }
      const personIds = new Set<number>();
      if (detail.ownerPersonId) {
        personIds.add(detail.ownerPersonId);
      }
      // dataScopeIds 仅在 CUSTOM_USER 时是用户ID（CUSTOM_ORG 时为组织ID）
      if (detail.startScope === 'CUSTOM_USER') {
        (detail.dataScopeIds ?? []).forEach((personId) => personIds.add(personId));
      }
      if (personIds.size > 0) {
        userTasks.push(fetchUsers({ ids: [...personIds] }));
      }
      await Promise.all(userTasks.map((task) => task.catch(() => {})));
    } catch {
      message.error('流程详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

Promise.all([
  getTemplateStatusOptions(),
  getStartScopeOptions(),
  getTemplateFeatureOptions(),
])
  .then(([statuses, startScopes, features]) => {
    statusOptions.value = statuses;
    startScopeOptions.value = startScopes;
    featureOptions.value = features;
  })
  .catch(() => {
    // 字典加载失败时使用内置兜底（getter 内部已处理），不阻塞表单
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
    const params: TemplateUpsertParams = {
      categoryId: editForm.categoryId as number,
      name: editForm.name,
      priority: editForm.priority ?? 0,
      startScope: editForm.startScope ?? 'ALL',
      status: editForm.status as TemplateStatus,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code;
    }
    if (editForm.description) {
      params.description = editForm.description;
    }
    if (editForm.icon) {
      params.icon = editForm.icon;
    }
    if (editForm.formId) {
      params.formId = editForm.formId;
    }
    if (editForm.ownerPersonId) {
      params.ownerPersonId = editForm.ownerPersonId;
      params.ownerPersonName = editForm.ownerPersonName;
    }
    // 自定义数据范围：仅自定义范围传（其余范围不传，由后端清理）
    if (isCustomScope.value && editForm.dataScopeIds?.length) {
      params.dataScopeIds = editForm.dataScopeIds;
    }
    // 特性位全量替换：勾选集 enabledFeatures + 未勾选集 disabledFeatures
    const allFeatures = featureOptions.value.map(
      (item) => item.code as TemplateFeature,
    );
    const enabledFeatures = editForm.features;
    const disabledFeatures = allFeatures.filter(
      (feature) => !enabledFeatures.includes(feature),
    );
    if (enabledFeatures.length > 0) {
      params.enabledFeatures = enabledFeatures;
    }
    if (disabledFeatures.length > 0) {
      params.disabledFeatures = disabledFeatures;
    }
    await upsertTemplateApi(params);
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
      <Form.Item label="所属分类" name="categoryId">
        <TreeSelect
          v-model:value="editForm.categoryId"
          allow-clear
          :loading="categoryLoading"
          placeholder="请选择流程分类"
          :tree-data="categoryTreeData"
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="流程编码" name="code">
        <!-- 流程编码为业务标识，编辑模式不允许修改（同表单/分类约定） -->
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="流程名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入流程名称" />
      </Form.Item>
      <Form.Item label="流程说明" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :auto-size="{ minRows: 2, maxRows: 4 }"
          placeholder="请输入流程说明"
        />
      </Form.Item>
      <Form.Item label="图标" name="icon">
        <Input v-model:value="editForm.icon" placeholder="图标URL或图标名（可选）" />
      </Form.Item>
      <Form.Item label="关联表单" name="formId">
        <Select
          v-model:value="editForm.formId"
          allow-clear
          placeholder="请选择已启用的表单（可选）"
          show-search
          :filter-option="false"
          :options="formOptions"
          @search="fetchForms"
          @focus="onFormFocus"
        />
      </Form.Item>
      <Form.Item label="流程管理员" name="ownerPersonId">
        <Select
          v-model:value="editForm.ownerPersonId"
          allow-clear
          placeholder="请选择流程管理员（可选）"
          show-search
          :filter-option="false"
          :loading="userSearching"
          :options="userOptions"
          @change="handleOwnerChange"
          @search="(keyword: string) => fetchUsers(keyword ? { keyword } : {})"
        />
      </Form.Item>
      <Form.Item label="可发起范围" name="startScope">
        <Select
          v-model:value="editForm.startScope"
          :options="
            startScopeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择可发起的数据范围"
        />
      </Form.Item>
      <Form.Item
        v-if="isCustomOrg"
        label="自定义组织"
        name="dataScopeIds"
        :extra="editForm.dataScopeIds?.length ? `已选 ${editForm.dataScopeIds.length} 个组织` : ''"
      >
        <TreeSelect
          v-model:value="editForm.dataScopeIds"
          multiple
          allow-clear
          :loading="orgLoading"
          placeholder="请选择可发起的组织"
          show-search
          :tree-data="orgTreeData"
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item
        v-else-if="isCustomUser"
        label="自定义用户"
        name="dataScopeIds"
        :extra="editForm.dataScopeIds?.length ? `已选 ${editForm.dataScopeIds.length} 个用户` : ''"
      >
        <Select
          v-model:value="editForm.dataScopeIds"
          mode="multiple"
          allow-clear
          placeholder="请选择可发起的用户"
          show-search
          :filter-option="false"
          :loading="userSearching"
          :options="userOptions"
          @search="(keyword: string) => fetchUsers(keyword ? { keyword } : {})"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          placeholder="请选择状态"
        />
      </Form.Item>
      <Form.Item label="流程特性" name="features">
        <Checkbox.Group
          v-model:value="editForm.features"
          :options="
            featureOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
