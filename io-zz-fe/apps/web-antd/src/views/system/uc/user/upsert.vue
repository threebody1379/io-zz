<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GenderType,
  MdmPostDTO,
  OrgTreeNode,
  RoleDTO,
  UserUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin, TreeSelect } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  GENDER_OPTIONS,
  getAppListApi,
  getMdmPostListApi,
  getOrgTreeApi,
  getRoleListApi,
  getUserDetailApi,
  getUserGenderOptions,
  upsertUserApi,
} from '#/api';

/** 编辑时的用户 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
  /** 后端返回的一次性明文密码（新增/重置密码且未显式传 password 时），交由父级全局弹窗提示 */
  rawPassword: [string];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 编辑详情回填中标记 */
const loading = ref(false);
const saving = ref(false);

/** 用户表单（关联 ID 集合以空数组表达“未选择”，保存时全量提交） */
const editFormRef = ref();
const editForm = reactive<{
  appId?: number;
  email?: string;
  gender?: GenderType;
  id?: number;
  nickName?: string;
  /** 初始密码：仅新增时由前端录入并提交；编辑不展示、不提交 */
  password?: string;
  orgId?: number;
  phone?: string;
  postCodes: string[];
  roleIds: number[];
  status?: EnableStatus;
  username: string;
}>({
  appId: undefined,
  email: undefined,
  gender: undefined,
  id: undefined,
  nickName: undefined,
  password: undefined,
  orgId: undefined,
  phone: undefined,
  postCodes: [],
  roleIds: [],
  status: 'ENABLE',
  username: '',
});

/** 状态下拉（EnableEnum 与 web-options 一致，直接内置） */
const STATUS_OPTIONS = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));

/** 性别下拉（web-options genders 优先，内置字典兜底） */
const genderOptions = ref<WebOption[]>([...GENDER_OPTIONS]);

/** 校验规则（编辑模式密码不要求必填） */
const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  appId: [{ required: true, message: '请选择所属应用', trigger: 'change' }],
  email: [{ type: 'email', message: '请输入正确的邮箱地址', trigger: 'blur' }],
  // 所属机构新增/编辑均必选（单部门模型，用户必须归属一个机构）
  orgId: [{ required: true, message: '请选择所属机构', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
}));

/** ---------- 所属应用（新增必选；编辑锁定） ---------- */
const appLoading = ref(false);
const appOptions = ref<{ label: string; value: number }[]>([]);

/** ---------- 机构单选（组织树） ---------- */
const orgLoading = ref(false);
const orgTreeData = ref<
  { children?: unknown[]; title: string; value: number }[]
>([]);

/** ---------- 岗位多选（主数据岗位，提交 code） ---------- */
const postLoading = ref(false);
const postOptions = ref<{ label: string; value: string }[]>([]);

/** ---------- 角色多选（角色量不大，平铺全量拉取） ---------- */
const roleLoading = ref(false);
const roleOptions = ref<{ label: string; value: number }[]>([]);

/** 加载所属应用选项 */
async function loadApps() {
  appLoading.value = true;
  try {
    // /app/list 全量返回，一次拉取即可作为候选
    const list = await getAppListApi();
    appOptions.value = list.map((item) => ({
      label: item.name,
      value: item.id,
    }));
    // 新增时默认选中第一个应用
    if (
      !isEdit.value &&
      editForm.appId === undefined &&
      appOptions.value.length
    ) {
      editForm.appId = appOptions.value[0]?.value;
    }
  } catch {
    appOptions.value = [];
  } finally {
    appLoading.value = false;
  }
}

/** 递归转换组织树为 a-tree-select 数据结构 */
function toTreeData(nodes: OrgTreeNode[]): {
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
      value: node.id,
    };
  });
}

/** 加载机构树候选 */
async function loadOrgTree() {
  orgLoading.value = true;
  try {
    orgTreeData.value = toTreeData(await getOrgTreeApi());
  } catch {
    orgTreeData.value = [];
  } finally {
    orgLoading.value = false;
  }
}

/** 加载主数据岗位候选（保存时提交岗位编码） */
async function loadPosts() {
  postLoading.value = true;
  try {
    const list = await getMdmPostListApi({});
    postOptions.value = list
      .filter((item: MdmPostDTO) => !!item.code)
      .map((item: MdmPostDTO) => ({
        label: `${item.name}（${item.code}）`,
        value: item.code as string,
      }));
  } catch {
    postOptions.value = [];
  } finally {
    postLoading.value = false;
  }
}

/** 加载角色候选 */
async function loadRoles() {
  roleLoading.value = true;
  try {
    const list = await getRoleListApi({ limitSize: 1000 });
    roleOptions.value = list.map((item: RoleDTO) => ({
      label: item.code ? `${item.name}（${item.code}）` : item.name,
      value: item.id,
    }));
  } catch {
    roleOptions.value = [];
  } finally {
    roleLoading.value = false;
  }
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.appId = undefined;
  editForm.email = undefined;
  editForm.gender = undefined;
  editForm.nickName = undefined;
  editForm.password = undefined;
  editForm.orgId = undefined;
  editForm.phone = undefined;
  editForm.postCodes = [];
  editForm.roleIds = [];
  editForm.status = 'ENABLE';
  editForm.username = '';
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 性别字典走 web-options（同路径缓存，不会重复请求）
    getUserGenderOptions().then((options) => {
      genderOptions.value = options;
    });
    // 候选数据加载失败不影响主流程，表单仍可填写
    await Promise.all([
      loadApps().catch(() => {}),
      loadOrgTree().catch(() => {}),
      loadPosts().catch(() => {}),
      loadRoles().catch(() => {}),
    ]);
    if (isEdit.value) {
      // 编辑：拉详情回填（含 needRoles 的角色明细，取 ID 集合回填）
      loading.value = true;
      try {
        const detail = await getUserDetailApi(id as number);
        editForm.id = detail.id;
        editForm.appId = detail.appId ?? undefined;
        editForm.username = detail.username;
        editForm.nickName = detail.nickName || undefined;
        editForm.gender = detail.gender;
        editForm.email = detail.email || undefined;
        editForm.phone = detail.phone || undefined;
        editForm.orgId = detail.orgId ?? undefined;
        editForm.postCodes = detail.postCodes ?? [];
        editForm.roleIds = detail.roles?.map((item) => item.id) ?? [];
        editForm.status = detail.status ?? 'ENABLE';
      } catch {
        message.error('用户详情加载失败');
      } finally {
        loading.value = false;
      }
    }
  },
  { immediate: true },
);

/** 去掉首尾空白，空字符串统一视为未填写 */
function normalize(value?: string): string | undefined {
  const trimmed = value?.trim();
  return trimmed ? trimmed : undefined;
}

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
  // 用户名做空白归一化兜底（required 规则挡不住纯空格）
  const username = normalize(editForm.username);
  if (!username) {
    message.warning('请输入用户名');
    return false;
  }
  saving.value = true;
  try {
    const params: UserUpsertParams = {
      appId: editForm.appId,
      // orgId 单值直属部门：新增/编辑均必选，校验通过后必定有值
      orgId: editForm.orgId,
      // 关联集合全量提交：空数组表示清空（与后端全量替换语义一致）
      postCodes: editForm.postCodes,
      roleIds: editForm.roleIds,
      status: editForm.status ?? 'ENABLE',
      username,
    };
    if (isEdit.value && editForm.id !== undefined) {
      params.id = editForm.id;
    }
    // 昵称：可选，留空不提交
    const nickName = normalize(editForm.nickName);
    if (nickName) {
      params.nickName = nickName;
    }
    const email = normalize(editForm.email);
    if (email) {
      params.email = email;
    }
    const phone = normalize(editForm.phone);
    if (phone) {
      params.phone = phone;
    }
    // 初始密码：仅新增时录入并随参数提交；编辑模式字段不展示，提交时必为空不传
    const password = normalize(editForm.password);
    if (!isEdit.value && password) {
      params.password = password;
    }
    if (editForm.gender) {
      params.gender = editForm.gender;
    }
    const result = await upsertUserApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    // 后端在涉及密码生成/重置时返回一次性 rawPassword，交由父级全局弹窗提示用户妥善转交
    if (result.rawPassword) {
      emit('rawPassword', result.rawPassword);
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
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="所属应用" name="appId">
        <Select
          v-model:value="editForm.appId"
          :disabled="isEdit"
          :loading="appLoading"
          :options="appOptions"
          placeholder="请选择所属应用"
        />
      </Form.Item>
      <Form.Item label="用户名" name="username">
        <template #extra>
          <span v-if="isEdit" class="text-xs text-text-tertiary">
            登录账号创建后不可修改
          </span>
        </template>
        <!-- 登录账号为业务标识，编辑模式不允许修改（同角色编码/应用编码约定） -->
        <Input
          v-model:value="editForm.username"
          :disabled="isEdit"
          placeholder="请输入用户名（登录账号）"
        />
      </Form.Item>
      <Form.Item label="昵称" name="nickName">
        <Input
          v-model:value="editForm.nickName"
          placeholder="请输入昵称（可选）"
        />
      </Form.Item>
      <Form.Item v-if="!isEdit" label="初始密码" name="password">
        <Input
          v-model:value="editForm.password"
          autocomplete="new-password"
          placeholder="请输入初始密码（可选，留空则由系统生成）"
          type="password"
        />
      </Form.Item>
      <Form.Item label="性别" name="gender">
        <Select
          v-model:value="editForm.gender"
          allow-clear
          :options="
            genderOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择性别"
        />
      </Form.Item>
      <Form.Item label="手机号" name="phone">
        <Input
          v-model:value="editForm.phone"
          placeholder="请输入手机号（可选）"
        />
      </Form.Item>
      <Form.Item label="邮箱" name="email">
        <Input
          v-model:value="editForm.email"
          placeholder="请输入邮箱（可选）"
        />
      </Form.Item>
      <Form.Item label="所属机构" name="orgId">
        <!-- 机构必选：去掉 allow-clear，避免清空后绕过必填校验 -->
        <TreeSelect
          v-model:value="editForm.orgId"
          :loading="orgLoading"
          :tree-data="orgTreeData"
          placeholder="请选择所属机构（单选）"
          show-search
          tree-default-expand-all
          tree-node-filter-prop="title"
        />
      </Form.Item>
      <Form.Item label="岗位" name="postCodes">
        <Select
          v-model:value="editForm.postCodes"
          allow-clear
          :loading="postLoading"
          :options="postOptions"
          mode="multiple"
          placeholder="请选择岗位（来自主数据，可多选）"
        />
      </Form.Item>
      <Form.Item label="角色" name="roleIds">
        <Select
          v-model:value="editForm.roleIds"
          allow-clear
          :loading="roleLoading"
          :options="roleOptions"
          mode="multiple"
          placeholder="请选择角色（可多选）"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select v-model:value="editForm.status" :options="STATUS_OPTIONS" />
      </Form.Item>
    </Form>
  </Spin>
</template>
