<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WorkGroupMemberDTO } from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Textarea,
} from 'ant-design-vue';

import {
  getWorkGroupDetailApi,
  getAccountPageApi,
  upsertWorkGroupApi,
} from '#/api';

/** 编辑时的工作组 ID，不传或为空表示新增 */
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
  code?: string;
  description?: string;
  id?: number;
  name: string;
  priority?: number;
  status: EnableStatus;
}>({
  code: undefined,
  description: undefined,
  name: '',
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入工作组名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** ---------- 成员（远程搜索用户，多选） ---------- */
const memberIds = ref<number[]>([]);
const memberOptions = ref<{ label: string; value: number }[]>([]);
const memberLoading = ref(false);
const memberNameMap = new Map<number, string>();
let searchTimer: ReturnType<typeof setTimeout> | undefined;

function userLabel(user: {
  id?: number;
  nickName?: string;
  accountName?: string;
}) {
  const name = user.nickName || user.accountName || `用户#${user.id}`;
  return user.accountName && user.accountName !== name
    ? `${name}（${user.accountName}）`
    : name;
}

/** 远程搜索成员候选（保留已选项，避免搜索结果变化导致回显丢失） */
async function loadUsers(keyword = '') {
  memberLoading.value = true;
  try {
    const pageData = await getAccountPageApi({
      page: 1,
      pageSize: 20,
      ...(keyword ? { keyNo: keyword } : {}),
    });
    const options = (pageData.records ?? [])
      .filter((user) => typeof user.id === 'number')
      .map((user) => {
        const id = user.id as number;
        memberNameMap.set(id, user.nickName || user.accountName || `用户#${id}`);
        return { label: userLabel(user), value: id };
      });
    const selected = memberOptions.value.filter((option) =>
      memberIds.value.includes(option.value),
    );
    memberOptions.value = [
      ...selected.filter(
        (option) => !options.some((item) => item.value === option.value),
      ),
      ...options,
    ];
  } finally {
    memberLoading.value = false;
  }
}

function handleUserSearch(value: string) {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => loadUsers(value.trim()), 300);
}

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = undefined;
  editForm.description = undefined;
  editForm.name = '';
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  memberIds.value = [];
  memberNameMap.clear();
  memberOptions.value = [];
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 新增时预置成员候选项
    void loadUsers();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getWorkGroupDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code || undefined;
      editForm.description = detail.description || undefined;
      editForm.name = detail.name;
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
      const members = detail.members ?? [];
      memberIds.value = members
        .map((member) => member.userId)
        .filter((value): value is number => typeof value === 'number');
      memberOptions.value = members
        .filter((member) => typeof member.userId === 'number')
        .map((member) => {
          const userId = member.userId as number;
          memberNameMap.set(userId, member.userName || `用户#${userId}`);
          return {
            label: member.userName || `用户#${userId}`,
            value: userId,
          };
        });
    } catch {
      message.error('工作组详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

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
    const members: WorkGroupMemberDTO[] = memberIds.value.map((userId) => {
      const member: WorkGroupMemberDTO = { userId };
      const userName = memberNameMap.get(userId);
      if (userName) {
        member.userName = userName;
      }
      return member;
    });
    await upsertWorkGroupApi({
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      ...(editForm.code ? { code: editForm.code } : {}),
      ...(editForm.description ? { description: editForm.description } : {}),
      priority: editForm.priority ?? 0,
      status: editForm.status,
      members,
    });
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
      <Form.Item label="工作组名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入工作组名称" />
      </Form.Item>
      <Form.Item label="工作组编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="说明" name="description">
        <Textarea
          v-model:value="editForm.description"
          :auto-size="{ maxRows: 3, minRows: 2 }"
          placeholder="可选：工作组用途说明"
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
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
        />
      </Form.Item>
      <Form.Item label="组成员">
        <Select
          v-model:value="memberIds"
          :filter-option="false"
          :loading="memberLoading"
          mode="multiple"
          :options="memberOptions"
          placeholder="搜索并选择成员（可多选）"
          show-search
          @search="handleUserSearch"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
