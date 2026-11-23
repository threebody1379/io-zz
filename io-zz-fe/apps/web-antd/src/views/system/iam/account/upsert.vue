<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  RoleDTO,
  PersonDTO,
  AccountUpsertParams,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getAppListApi,
  getPersonListApi,
  getRoleListApi,
  getAccountDetailApi,
  getAccountListApi,
  upsertAccountApi,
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

/** 用户表单：仅账号字段 + 人员关联，人员基本信息不在本表单维护 */
const editFormRef = ref();
const editForm = reactive<{
  appId?: number;
  email?: string;
  id?: number;
  /** 初始密码：仅新增时由前端录入并提交；编辑不展示、不提交 */
  password?: string;
  domainId?: number;
  phone?: string;
  roleIds: number[];
  status?: EnableStatus;
  accountName: string;
}>({
  appId: undefined,
  email: undefined,
  id: undefined,
  password: undefined,
  domainId: undefined,
  phone: undefined,
  roleIds: [],
  status: 'ENABLE',
  accountName: '',
});

/** 编辑时来自主数据的人员信息（只读展示） */
const personInfo = ref<PersonDTO>();

/** 状态下拉 */
const STATUS_OPTIONS = ENABLE_STATUS_OPTIONS.map((item) => ({
  label: item.name,
  value: item.code,
}));

/** 校验规则 */
const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  appId: [{ required: true, message: '请选择所属应用', trigger: 'change' }],
  email: [{ type: 'email', message: '请输入正确的邮箱地址', trigger: 'blur' }],
  domainId: [{ required: true, message: '请选择关联人员', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  accountName: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
}));

/** 所属应用 */
const appLoading = ref(false);
const appOptions = ref<{ label: string; value: number }[]>([]);

/** 关联人员（主数据远程搜索，保留工号/联系方式用于创建时回填账号） */
interface PersonOption {
  code?: string;
  email?: string;
  label: string;
  mobile?: string;
  name?: string;
  value: number;
}
const personLoading = ref(false);
const personOptions = ref<PersonOption[]>([]);

/** 角色多选 */
const roleLoading = ref(false);
const roleOptions = ref<{ label: string; value: number }[]>([]);

/** 加载所属应用选项（仅启用应用可作为新账号的所属应用） */
async function loadApps() {
  appLoading.value = true;
  try {
    const list = await getAppListApi({ status: 'ENABLE' });
    appOptions.value = list.map((item) => ({
      label: item.name,
      value: item.id,
    }));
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

/** 远程搜索主数据人员（按编码 / 姓名） */
async function loadPersons(keyword?: string) {
  personLoading.value = true;
  try {
    const list = await getPersonListApi({
      keyword: keyword?.trim() || undefined,
      status: 'ENABLE',
      limitSize: 100,
    });
    personOptions.value = list
      .filter((item) => item.id !== undefined)
      .map((item) => ({
        code: item.code,
        email: item.email,
        label: item.code ? `${item.name}（${item.code}）` : item.name,
        mobile: item.mobile,
        name: item.name,
        value: item.id as number,
      }));
  } catch {
    personOptions.value = [];
  } finally {
    personLoading.value = false;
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

/** 创建模式下选择人员：工号作为登录账号、手机号与邮箱一并回填，均可在保存前调整 */
function handlePersonChange(value: unknown) {
  if (isEdit.value || typeof value !== 'number') {
    return;
  }
  const person = personOptions.value.find((item) => item.value === value);
  if (!person) {
    return;
  }
  if (person.code) {
    editForm.accountName = person.code;
  }
  editForm.phone = person.mobile || undefined;
  editForm.email = person.email || undefined;
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.appId = undefined;
  editForm.email = undefined;
  editForm.password = undefined;
  editForm.domainId = undefined;
  editForm.phone = undefined;
  editForm.roleIds = [];
  editForm.status = 'ENABLE';
  editForm.accountName = '';
  personInfo.value = undefined;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 候选数据加载失败不影响主流程，表单仍可填写
    await Promise.all([
      loadApps().catch(() => {}),
      loadPersons().catch(() => {}),
      loadRoles().catch(() => {}),
    ]);
    if (isEdit.value) {
      loading.value = true;
      try {
        const detail = await getAccountDetailApi(id as number);
        editForm.id = detail.id;
        editForm.appId = detail.appId ?? undefined;
        editForm.accountName = detail.accountName;
        editForm.email = detail.email || undefined;
        editForm.phone = detail.phone || undefined;
        editForm.domainId = detail.domainId ?? undefined;
        editForm.roleIds = detail.roles?.map((item) => item.id) ?? [];
        editForm.status = detail.status ?? 'ENABLE';
        personInfo.value = detail.person;
        // 保证编辑时当前人员出现在下拉候选中
        if (detail.person?.id) {
          personOptions.value = [
            {
              code: detail.person.code,
              label: detail.person.code
                ? `${detail.person.name}（${detail.person.code}）`
                : detail.person.name || '',
              name: detail.person.name,
              value: detail.person.id,
            },
            ...personOptions.value.filter((item) => item.value !== detail.person?.id),
          ];
        }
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
    return false;
  }
  const accountName = normalize(editForm.accountName);
  if (!accountName) {
    message.warning('请输入用户名');
    return false;
  }
  saving.value = true;
  try {
    // 创建前校验同一人员在同一应用下尚未开通账号，避免重复创建
    if (!isEdit.value && editForm.appId !== undefined && editForm.domainId !== undefined) {
      const exist = await getAccountListApi({
        appId: editForm.appId,
        domainId: editForm.domainId,
        domainType: 'EMPLOYEE',
      });
      if (exist.length > 0) {
        message.error('该人员在此应用下已存在账号');
        return false;
      }
    }
    const params: AccountUpsertParams = {
      appId: editForm.appId,
      domainId: editForm.domainId,
      roleIds: editForm.roleIds,
      status: editForm.status ?? 'ENABLE',
      accountName,
    };
    if (isEdit.value && editForm.id !== undefined) {
      params.id = editForm.id;
    } else {
      // 创建账号固定关联人员主档（domainId 即 md_person.id）
      params.domainType = 'EMPLOYEE';
    }
    const email = normalize(editForm.email);
    if (email) {
      params.email = email;
    }
    const phone = normalize(editForm.phone);
    if (phone) {
      params.phone = phone;
    }
    // 初始密码：仅新增时录入并随参数提交
    const password = normalize(editForm.password);
    if (!isEdit.value && password) {
      params.password = password;
    }
    const result = await upsertAccountApi(params);
    message.success(isEdit.value ? '修改成功' : '创建成功');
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
      <Form.Item label="关联人员" name="domainId">
        <template #extra>
          <span class="text-xs text-text-tertiary">
            先搜索并选择人员，工号 / 手机号 / 邮箱将自动回填；姓名 / 头像 / 部门 / 岗位由人员主数据维护
            <template v-if="personInfo?.orgs?.length">
              ；当前部门：{{ personInfo.orgs.map((item) => item.name).join('、') }}
            </template>
            <template v-if="personInfo?.posts?.length">
              ；当前岗位：{{ personInfo.posts.map((item) => item.name).join('、') }}
            </template>
          </span>
        </template>
        <Select
          v-model:value="editForm.domainId"
          :loading="personLoading"
          :options="personOptions"
          :show-search="true"
          :filter-option="false"
          placeholder="输入姓名或工号搜索人员"
          @change="handlePersonChange"
          @search="loadPersons"
        />
      </Form.Item>
      <Form.Item label="用户名" name="accountName">
        <template #extra>
          <span v-if="isEdit" class="text-xs text-text-tertiary">
            登录账号创建后不可修改
          </span>
          <span v-else class="text-xs text-text-tertiary">
            默认取关联人员的工号，可修改（同一应用下唯一）
          </span>
        </template>
        <Input
          v-model:value="editForm.accountName"
          :disabled="isEdit"
          placeholder="请输入用户名（登录账号）"
        />
      </Form.Item>
      <Form.Item label="手机号" name="phone">
        <template #extra>
          <span v-if="!isEdit" class="text-xs text-text-tertiary">
            默认取关联人员的手机号，可修改
          </span>
        </template>
        <Input
          v-model:value="editForm.phone"
          placeholder="请输入手机号（可选，登录标识）"
        />
      </Form.Item>
      <Form.Item label="邮箱" name="email">
        <template #extra>
          <span v-if="!isEdit" class="text-xs text-text-tertiary">
            默认取关联人员的邮箱，可修改
          </span>
        </template>
        <Input
          v-model:value="editForm.email"
          placeholder="请输入邮箱（可选，登录标识）"
        />
      </Form.Item>
      <Form.Item label="所属应用" name="appId">
        <Select
          v-model:value="editForm.appId"
          :disabled="isEdit"
          :loading="appLoading"
          :options="appOptions"
          placeholder="请选择所属应用"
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
