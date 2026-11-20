<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AnnounceDTO,
  AnnounceScope,
  AnnounceStatus,
  AnnounceUpsertParams,
  MdmOrgTreeNode,
  AccountDTO,
  WebOption,
} from '#/api';

import dayjs from 'dayjs';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import {
  DatePicker,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getAnnounceBizTypeOptions,
  getAnnounceDetailApi,
  getAnnounceScopeOptions,
  getAnnounceStatusOptions,
  getMdmOrgTreeApi,
  getAccountPageApi,
  upsertAnnounceApi,
} from '#/api';
import { DATE_TIME_FORMAT, DATE_TIME_FORMAT_ISO } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();

const editForm = reactive<{
  bizType?: string;
  content?: string;
  expireTime?: dayjs.Dayjs | null;
  id?: number;
  priority?: number;
  scope?: AnnounceScope;
  scopeIds: number[];
  status?: AnnounceStatus;
  title?: string;
}>({
  bizType: undefined,
  content: undefined,
  expireTime: null,
  id: undefined,
  priority: 0,
  scope: 'ALL',
  scopeIds: [],
  status: 'DRAFT',
  title: '',
});

/** 业务类型下拉选项（前端通用配置字典 AnnounceBizType，缓存复用） */
const bizTypeOptions = ref<WebOption[]>([]);

const statusOptions = ref<WebOption[]>([]);
const scopeOptions = ref<WebOption[]>([]);

/** 机构树（scope=ORG 时范围选择） */
const orgLoading = ref(false);
const orgTreeData = ref<
  { children?: unknown[]; title: string; value: number }[]
>([]);

/** 用户候选（scope=USER 时范围选择，拉前 100 条） */
const userLoading = ref(false);
const userOptions = ref<{ label: string; value: number }[]>([]);

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  title: [{ required: true, message: '请输入公告标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入公告内容', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  scope: [{ required: true, message: '请选择可见范围', trigger: 'change' }],
  // scope 非「全部」时，范围 ID 必选
  scopeIds:
    editForm.scope === 'ALL'
      ? []
      : [
          {
            validator: (_rule: RuleObject, value: number[]) => {
              if (!value?.length) {
                return Promise.reject(new Error('请选择可见范围对象'));
              }
              return Promise.resolve();
            },
            trigger: 'change',
          },
        ],
}));

/** 递归转换组织树为 a-tree-select 数据结构 */
function toTreeData(nodes: MdmOrgTreeNode[]): {
  children?: unknown[];
  title: string;
  value: number;
}[] {
  return nodes.map((node) => {
    const children = node.children?.length
      ? toTreeData(node.children)
      : undefined;
    return {
      children: children && children.length > 0 ? children : undefined,
      title: node.name,
      value: node.id as number,
    };
  });
}

function resetForm() {
  editForm.id = undefined;
  editForm.bizType = undefined;
  editForm.title = '';
  editForm.content = undefined;
  editForm.status = 'DRAFT';
  editForm.scope = 'ALL';
  editForm.scopeIds = [];
  editForm.priority = 0;
  editForm.expireTime = null;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    await Promise.all([
      getAnnounceStatusOptions().then((options) => {
        statusOptions.value = options;
      }),
      getAnnounceScopeOptions().then((options) => {
        scopeOptions.value = options;
      }),
      getAnnounceBizTypeOptions().then((options) => {
        bizTypeOptions.value = options;
      }),
      loadOrgTree().catch(() => {}),
      loadUsers().catch(() => {}),
    ]);
    if (isEdit.value) {
      loading.value = true;
      try {
        const detail: AnnounceDTO = await getAnnounceDetailApi(id as number);
        editForm.id = detail.id;
        editForm.bizType = detail.bizType;
        editForm.title = detail.title ?? '';
        editForm.content = detail.content;
        editForm.status = detail.status ?? 'DRAFT';
        editForm.scope = detail.scope ?? 'ALL';
        editForm.scopeIds = detail.scopeIds ?? [];
        editForm.priority = detail.priority ?? 0;
        editForm.expireTime = detail.expireTime
          ? dayjs(detail.expireTime)
          : null;
      } catch {
        message.error('公告详情加载失败');
      } finally {
        loading.value = false;
      }
    }
  },
  { immediate: true },
);

/** 加载机构树候选（scope=ORG 范围选择用） */
async function loadOrgTree() {
  orgLoading.value = true;
  try {
    orgTreeData.value = toTreeData(await getMdmOrgTreeApi());
  } catch {
    orgTreeData.value = [];
  } finally {
    orgLoading.value = false;
  }
}

/** 加载用户候选（scope=USER 范围选择用，拉前 100 条） */
async function loadUsers() {
  userLoading.value = true;
  try {
    const res = await getAccountPageApi({ page: 1, pageSize: 100 });
    userOptions.value = (res.records ?? []).map((item: AccountDTO) => ({
      label: item.nickName || item.accountName,
      value: item.id,
    }));
  } catch {
    userOptions.value = [];
  } finally {
    userLoading.value = false;
  }
}

/** 切换可见范围为「全部」时清空范围 ID */
watch(
  () => editForm.scope,
  (scope) => {
    if (scope === 'ALL') {
      editForm.scopeIds = [];
    }
    editFormRef.value?.clearValidate?.('scopeIds');
  },
);

async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  const title = editForm.title?.trim();
  if (!title) {
    message.warning('请输入公告标题');
    return false;
  }
  saving.value = true;
  try {
    const params: AnnounceUpsertParams = {
      // 范围 ID：仅 scope 非「全部」时提交，全部时忽略
      bizType: editForm.bizType?.trim() || undefined,
      content: editForm.content?.trim() || undefined,
      priority: editForm.priority ?? 0,
      scope: editForm.scope as AnnounceScope,
      scopeIds: editForm.scope === 'ALL' ? [] : editForm.scopeIds,
      status: editForm.status as AnnounceStatus,
      title,
    };
    if (isEdit.value && editForm.id !== undefined) {
      params.id = editForm.id;
    }
    if (editForm.expireTime) {
      params.expireTime = editForm.expireTime.format(DATE_TIME_FORMAT_ISO);
    }
    await upsertAnnounceApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });

onMounted(() => {
  getAnnounceStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getAnnounceScopeOptions().then((options) => {
    scopeOptions.value = options;
  });
  getAnnounceBizTypeOptions().then((options) => {
    bizTypeOptions.value = options;
  });
});
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="业务类型" name="bizType">
        <Select
          v-model:value="editForm.bizType"
          allow-clear
          :loading="!bizTypeOptions.length"
          :options="
            bizTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择业务类型"
        />
      </Form.Item>
      <Form.Item label="公告标题" name="title">
        <Input
          v-model:value="editForm.title"
          allow-clear
          placeholder="请输入公告标题"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="可见范围" name="scope">
        <Select
          v-model:value="editForm.scope"
          placeholder="请选择可见范围"
          :options="
            scopeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item
        v-if="editForm.scope === 'ORG'"
        label="指定机构"
        name="scopeIds"
      >
        <TreeSelect
          v-model:value="editForm.scopeIds"
          :loading="orgLoading"
          :max-tag-count="3"
          :tree-data="orgTreeData"
          multiple
          placeholder="请选择可见机构（可多选）"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item
        v-else-if="editForm.scope === 'USER'"
        label="指定用户"
        name="scopeIds"
      >
        <Select
          v-model:value="editForm.scopeIds"
          :loading="userLoading"
          :max-tag-count="3"
          :options="userOptions"
          mode="multiple"
          placeholder="请选择可见用户（可多选）"
          show-search
        />
      </Form.Item>
      <Form.Item label="优先级" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="过期时间" name="expireTime">
        <DatePicker
          v-model:value="editForm.expireTime"
          class="w-full"
          :format="DATE_TIME_FORMAT"
          placeholder="留空表示长期有效"
          show-time
        />
      </Form.Item>
      <Form.Item label="公告内容" name="content">
        <Input.TextArea
          v-model:value="editForm.content"
          :maxlength="2000"
          :rows="5"
          allow-clear
          placeholder="请输入公告内容"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
