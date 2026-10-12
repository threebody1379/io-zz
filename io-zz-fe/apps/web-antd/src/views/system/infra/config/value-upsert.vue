<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  ConfigType,
  ConfigValueDTO,
  ConfigValueStatus,
  ConfigValueTreeNodeDTO,
  ConfigValueType,
  ConfigValueUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, TreeSelect } from 'ant-design-vue';

import {
  getConfigValueStatusOptions,
  getConfigValueTreeApi,
  getConfigValueTypeOptions,
  upsertConfigValueApi,
} from '#/api';

/** antd TreeSelect 节点结构（title/value/children） */
interface ConfigValueTreeOption {
  children?: ConfigValueTreeOption[];
  /** 节点无名称，以配置项编码展示 */
  title: string;
  value: number;
}

const props = defineProps<{
  /** 所属配置 id（新增时后端据此创建，编辑时不可修改） */
  configId: number;
  /** 配置结构类型：LIST 无父级概念；TREE 展示「父级配置项」选择 */
  configType: ConfigType;
  /** 新增时的默认父级 id（「新增子级」入口传入；不传/0 表示新增顶级） */
  defaultParentId?: number;
  /** 编辑的配置项（不传表示新增） */
  record?: ConfigValueDTO;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新数据） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 保存中标记 */
const saving = ref(false);

const editFormRef = ref();

/** 空值处理：空字符串统一转为 undefined */
const trimText = (value?: string) => value?.trim() || undefined;

const editForm = reactive<{
  code?: string;
  id?: number;
  parentId?: number;
  priority?: number;
  remark?: string;
  status?: ConfigValueStatus;
  value?: string;
  valueType?: ConfigValueType;
}>({
  code: '',
  id: undefined,
  parentId: undefined,
  priority: undefined,
  remark: '',
  status: 'ENABLE',
  value: '',
  valueType: 'TEXT',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入配置项编码', trigger: 'blur' }],
  valueType: [{ required: true, message: '请选择值类型', trigger: 'change' }],
  value: [
    {
      // 配置内容随值类型联动校验：JSON_OBJECT / JSON_ARRAY 须为合法 JSON 且结构与类型一致
      validator: (_rule: RuleObject, value?: string) => {
        if (editForm.valueType === 'TEXT') {
          return Promise.resolve();
        }
        const content = trimText(value);
        if (!content) {
          return Promise.reject(
            new Error(
              editForm.valueType === 'JSON_OBJECT'
                ? '请输入 JSON 对象内容'
                : '请输入 JSON 数组内容',
            ),
          );
        }
        let parsed: unknown;
        try {
          parsed = JSON.parse(content);
        } catch (error) {
          return Promise.reject(new Error(`JSON 格式不正确：${(error as Error).message}`));
        }
        if (
          editForm.valueType === 'JSON_OBJECT' &&
          (!parsed || typeof parsed !== 'object' || Array.isArray(parsed))
        ) {
          return Promise.reject(new Error('JSON 内容需为对象，如 {"key": "value"}'));
        }
        if (editForm.valueType === 'JSON_ARRAY' && !Array.isArray(parsed)) {
          return Promise.reject(new Error('JSON 内容需为数组，如 [1, 2]'));
        }
        return Promise.resolve();
      },
      trigger: 'blur',
    },
  ],
};

/** 状态/值类型下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);
const valueTypeOptions = ref<WebOption[]>([]);

/** 配置内容是否为 JSON 结构（对象/数组）：等宽展示并校验合法性 */
const isJsonValueType = computed(() => editForm.valueType !== 'TEXT');

/** 配置内容占位提示（随值类型联动） */
const valuePlaceholder = computed(() => {
  if (editForm.valueType === 'JSON_OBJECT') {
    return '输入合法的 JSON 对象，如 {"name": "zz", "age": 1}';
  }
  if (editForm.valueType === 'JSON_ARRAY') {
    return '输入合法的 JSON 数组，如 [1, 2, {"key": "value"}]';
  }
  return '输入文本内容';
});

/** 父级树形选项（来自 /config-value/tree，编辑时排除自身避免成环） */
const parentTreeOptions = ref<ConfigValueTreeOption[]>([]);
const parentLoading = ref(false);

/** 将后端树转为 antd TreeSelect 结构，并排除指定节点（父级不能是自身） */
function buildParentOptions(
  nodes?: ConfigValueTreeNodeDTO[],
  excludeId?: number,
): ConfigValueTreeOption[] {
  if (!nodes) {
    return [];
  }
  return nodes
    .filter((node) => node.id !== excludeId)
    .map((node) => ({
      children: buildParentOptions(node.children, excludeId),
      title: node.code ?? String(node.id),
      value: node.id as number,
    }));
}

/** 树形配置下加载父级候选（编辑时排除自身） */
async function loadParentOptions() {
  if (props.configType !== 'TREE') {
    parentTreeOptions.value = [];
    return;
  }
  parentLoading.value = true;
  try {
    const tree = await getConfigValueTreeApi({ configId: props.configId }).catch(() => []);
    parentTreeOptions.value = buildParentOptions(tree, isEdit.value ? editForm.id : undefined);
  } catch {
    parentTreeOptions.value = [];
  } finally {
    parentLoading.value = false;
  }
}

/** 初始化/回填表单（编辑回填 record；新增使用默认值与默认父级） */
watch(
  () => props.record,
  async () => {
    isEdit.value = !!props.record?.id;
    const record = props.record;
    editForm.id = record?.id;
    editForm.code = record?.code ?? '';
    editForm.value = record?.value ?? '';
    editForm.valueType = record?.valueType ?? 'TEXT';
    editForm.priority = record?.priority;
    editForm.status = record?.status ?? 'ENABLE';
    editForm.remark = record?.remark ?? '';
    // 后端顶级 parentId 统一为 0，视为「未选择父级」（不传表示顶级）
    const parentId = isEdit.value
      ? (record?.parentId && record.parentId > 0 ? record.parentId : undefined)
      : (props.defaultParentId && props.defaultParentId > 0 ? props.defaultParentId : undefined);
    editForm.parentId = parentId;
    await loadParentOptions();
  },
  { immediate: true },
);

// 值类型切换后重估配置内容校验，避免旧类型下遗留的错误提示
watch(
  () => editForm.valueType,
  () => {
    editFormRef.value?.clearValidate?.('value');
  },
);

// 下拉字典走 web-options 缓存，内部含内置兜底，不会抛错
getConfigValueStatusOptions().then((options) => {
  statusOptions.value = options;
});
getConfigValueTypeOptions().then((options) => {
  valueTypeOptions.value = options;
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
    const params: ConfigValueUpsertParams = {
      configId: props.configId,
      code: trimText(editForm.code) ?? '',
      value: trimText(editForm.value),
      valueType: editForm.valueType as ConfigValueType,
      priority: editForm.priority,
      status: editForm.status as ConfigValueStatus,
      remark: trimText(editForm.remark),
      // 编辑：携带 id；树形始终上报父级：未选择/清空统一为 0（顶级）。
      // 注意后端 updateById 忽略 null 字段，编辑时若想将节点移回顶级必须显式传 0
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      ...(props.configType === 'TREE' ? { parentId: editForm.parentId ?? 0 } : {}),
    };
    await upsertConfigValueApi(params);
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
  <Alert
    class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
    message="配置项说明"
    show-icon
    type="info"
  >
    <template #description>
      <ul class="ml-4 list-disc space-y-1">
        <li>
          配置项编码（code）在同一配置下唯一，业务服务通过编码取配置内容。
        </li>
        <li v-if="configType === 'TREE'">
          树形配置通过「父级配置项」组织层级：不选择表示顶级；父级不能是自身。
        </li>
        <li>
          先选<b>值类型</b>，再填配置内容：TEXT 直接使用字符串内容；
          JSON_OBJECT / JSON_ARRAY 的内容须为合法 JSON（保存前自动校验格式与结构一致性），
          由消费端解析。
        </li>
        <li>优先级用于排序展示（不填默认 100，数值越小越靠前）；禁用状态不参与业务匹配。</li>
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
    <Form.Item label="配置项编码" name="code">
      <Input v-model:value="editForm.code" placeholder="同配置下唯一，如 rss_url" />
    </Form.Item>
    <Form.Item v-if="configType === 'TREE'" label="父级配置项" name="parentId">
      <TreeSelect
        v-model:value="editForm.parentId"
        :allow-clear="true"
        :loading="parentLoading"
        :tree-data="parentTreeOptions"
        placeholder="不选择表示顶级"
      />
    </Form.Item>
    <Form.Item label="值类型" name="valueType">
      <Select
        v-model:value="editForm.valueType"
        placeholder="请选择值类型"
        :options="valueTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
      />
    </Form.Item>
    <Form.Item
      label="配置内容"
      name="value"
      :extra="isJsonValueType ? '保存前自动校验 JSON 格式与结构一致性' : undefined"
    >
      <Input.TextArea
        v-model:value="editForm.value"
        :class="isJsonValueType ? 'font-mono' : ''"
        :rows="isJsonValueType ? 6 : 3"
        allow-clear
        :placeholder="valuePlaceholder"
      />
    </Form.Item>
    <Form.Item label="优先级" name="priority">
      <InputNumber
        v-model:value="editForm.priority"
        :min="0"
        class="w-full"
        placeholder="默认 100，越小越靠前"
      />
    </Form.Item>
    <Form.Item label="状态" name="status">
      <Select
        v-model:value="editForm.status"
        placeholder="请选择状态"
        :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
      />
    </Form.Item>
    <Form.Item label="备注" name="remark">
      <Input.TextArea
        v-model:value="editForm.remark"
        :rows="2"
        :maxlength="200"
        allow-clear
        placeholder="选填"
      />
    </Form.Item>
  </Form>
</template>
