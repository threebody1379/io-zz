<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MemberCategoryTreeNode,
  MemberDTO,
  MemberSource,
  WebOption,
} from '#/api/member';

import { computed, reactive, ref, watch } from 'vue';

import {
  DatePicker,
  Form,
  Input,
  message,
  Modal,
  Select,
  Spin,
  Switch,
  TreeSelect,
} from 'ant-design-vue';

import {
  getAppListApi,
  getMemberCategoryTreeApi,
  getMemberDetailApi,
  getMemberSourceOptions,
  getMemberStatusOptions,
  upsertMemberApi,
} from '#/api/member';
import { createMobileRule } from '#/utils/validate';

import UserSelect from '../components/user-select.vue';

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
  /** 创建系统登录用户时账号所属的应用（iam 应用ID，手动选择） */
  appId?: number;
  birthday?: string;
  /** 会员分类ID（undefined 表示未选择，编辑提交时显式置空） */
  categoryId?: number;
  /** 是否同时创建系统登录用户（仅新增生效） */
  createUser: boolean;
  id?: number;
  nickname: string;
  phone: string;
  source?: MemberSource;
  status?: EnableStatus;
  tags: string[];
  /** 关联的系统登录用户ID（iam 侧用户，编辑时可选，undefined 表示不关联） */
  userId?: number;
}>({
  nickname: '',
  phone: '',
  birthday: undefined,
  categoryId: undefined,
  tags: [],
  source: undefined,
  createUser: false,
  appId: undefined,
  status: 'ENABLE',
  userId: undefined,
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    createMobileRule(),
  ],
  source: [{ required: true, message: '请选择注册来源', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

/** 可开通登录账号的应用（iam_app，仅启用状态） */
const appLoading = ref(false);
const appOptions = ref<{ label: string; value: number }[]>([]);

/** 勾选创建登录用户时，所属应用必填 */
const appRules = computed<RuleObject[]>(() =>
  !isEdit.value && editForm.createUser
    ? [{ required: true, message: '请选择所属应用', trigger: 'change' }]
    : [],
);

const categoryTree = ref<MemberCategoryTreeNode[]>([]);
const categoryTreeLoading = ref(false);

interface CategoryTreeSelectData {
  children?: CategoryTreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

/** 只展示启用的分类，禁用分类不可选（后端也会拒绝引用） */
const categoryTreeData = computed<CategoryTreeSelectData[]>(() => {
  const convert = (nodes: MemberCategoryTreeNode[]): CategoryTreeSelectData[] =>
    nodes
      .filter((node) => node.status !== 'DISABLE' || node.id === editForm.categoryId)
      .map((node) => {
        const children = convert(node.children ?? []);
        return {
          children: children.length > 0 ? children : undefined,
          disabled: node.status === 'DISABLE',
          title: node.name,
          value: node.id,
        };
      });
  return convert(categoryTree.value);
});

async function loadCategoryTree() {
  categoryTreeLoading.value = true;
  try {
    categoryTree.value = await getMemberCategoryTreeApi({ limitSize: 2000 });
  } catch {
    categoryTree.value = [];
  } finally {
    categoryTreeLoading.value = false;
  }
}

function resetForm() {
  editForm.id = undefined;
  editForm.nickname = '';
  editForm.phone = '';
  editForm.birthday = undefined;
  editForm.categoryId = undefined;
  editForm.tags = [];
  editForm.source = undefined;
  editForm.createUser = false;
  editForm.appId = undefined;
  editForm.status = 'ENABLE';
  editForm.userId = undefined;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    await loadCategoryTree();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail: MemberDTO = await getMemberDetailApi(id as number);
      editForm.id = detail.id;
      editForm.nickname = detail.nickname ?? '';
      editForm.phone = detail.phone ?? '';
      editForm.birthday = detail.birthday;
      editForm.categoryId = detail.categoryId ?? undefined;
      editForm.tags = detail.tags ?? [];
      editForm.source = detail.source;
      editForm.status = detail.status ?? 'ENABLE';
      // userId 为 0 表示未关联，统一收敛为 undefined 便于选择器清空
      editForm.userId = detail.userId && detail.userId > 0 ? detail.userId : undefined;
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMemberSourceOptions().then((options) => {
  sourceOptions.value = options;
});

/** 加载可选应用（仅启用状态），勾选创建登录用户时才拉取 */
async function loadAppOptions() {
  appLoading.value = true;
  try {
    const list = await getAppListApi({ status: 'ENABLE' });
    appOptions.value = list.map((item) => ({ label: item.name, value: item.id }));
  } catch {
    appOptions.value = [];
    message.error('应用列表加载失败');
  } finally {
    appLoading.value = false;
  }
}

watch(
  () => editForm.createUser,
  (createUser) => {
    if (createUser && appOptions.value.length === 0 && !appLoading.value) {
      loadAppOptions();
    }
  },
);

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const { rawPassword } = await upsertMemberApi({
      nickname: editForm.nickname,
      phone: editForm.phone,
      birthday: editForm.birthday,
      // 标签全量替换：空数组表示清空
      tags: editForm.tags,
      source: editForm.source,
      status: editForm.status,
      // 分类清空按属性名显式置空；新增未选则不传
      ...(editForm.categoryId !== undefined
        ? { categoryId: editForm.categoryId }
        : (isEdit.value ? { updateNullFields: ['categoryId'] } : {})),
      // 创建系统登录用户仅新增时生效，编辑不回传，避免误触发
      ...(!isEdit.value && editForm.createUser && editForm.appId
        ? { createUser: true, appId: editForm.appId }
        : {}),
      // 关联用户仅编辑时可改：清空选择回传 0（后端约定 0 表示未关联）
      ...(isEdit.value ? { userId: editForm.userId ?? 0 } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    });
    message.success(isEdit.value ? '修改成功' : '新增成功');
    if (rawPassword) {
      // 初始密码只在创建时返回一次，管理员需转交会员并提示尽快修改
      Modal.success({
        title: '系统登录用户已创建',
        content: `登录名：${editForm.phone}，初始密码：${rawPassword}。请及时转交会员，并提示其登录后修改密码。`,
        okText: '我知道了',
      });
    }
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
      :label-col="{ span: 6 }"
      label-wrap
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="昵称" name="nickname">
        <Input v-model:value="editForm.nickname" placeholder="请输入昵称" />
      </Form.Item>
      <Form.Item label="手机号" name="phone">
        <Input v-model:value="editForm.phone" placeholder="请输入手机号" />
      </Form.Item>
      <Form.Item label="生日" name="birthday">
        <DatePicker
          v-model:value="editForm.birthday"
          class="w-full"
          placeholder="请选择生日"
          value-format="YYYY-MM-DD"
        />
      </Form.Item>
      <Form.Item label="会员分类" name="categoryId">
        <TreeSelect
          v-model:value="editForm.categoryId"
          allow-clear
          class="w-full"
          :loading="categoryTreeLoading"
          :tree-data="categoryTreeData"
          placeholder="不选择则未分类"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="注册来源" name="source">
        <Select
          v-model:value="editForm.source"
          :options="sourceOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择注册来源"
        />
      </Form.Item>
      <Form.Item label="会员标签" name="tags">
        <Select
          v-model:value="editForm.tags"
          :options="editForm.tags.map((item) => ({ label: item, value: item }))"
          mode="tags"
          placeholder="输入后回车添加，如 VIP"
        />
      </Form.Item>
      <Form.Item v-if="!isEdit" label="系统登录用户">
        <div class="flex items-center gap-2">
          <Switch v-model:checked="editForm.createUser" />
          <span class="text-xs text-muted-foreground">
            开启后以手机号作为登录名开通账号，初始密码保存成功后一次性提示
          </span>
        </div>
      </Form.Item>
      <!-- 账号必须归属某个 iam 应用（决定能登录哪个端），由使用者手动指定 -->
      <Form.Item
        v-if="!isEdit && editForm.createUser"
        label="所属应用"
        name="appId"
        :rules="appRules"
      >
        <Select
          v-model:value="editForm.appId"
          allow-clear
          :loading="appLoading"
          :options="appOptions"
          placeholder="请选择登录账号所属应用"
          show-search
        />
      </Form.Item>
      <!-- 关联的系统登录用户：仅编辑可改（新增走"系统登录用户"开关自动创建） -->
      <Form.Item v-if="isEdit" label="关联用户" name="userId">
        <UserSelect v-model:value="editForm.userId" />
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
