<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, TicketGroupItemDTO } from '#/api';

import { onMounted, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin } from 'ant-design-vue';

import { getTicketGroupDetailApi, getUserPageApi, upsertTicketGroupApi } from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  code: string;
  id?: number;
  name: string;
  orgId?: number;
  status: EnableStatus;
}>({
  code: '',
  name: '',
  orgId: undefined,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  code: [{ required: true, message: '请输入班组编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入班组名称', trigger: 'blur' }],
};

/** 成员多选（远程搜用户） */
const memberIds = ref<number[]>([]);
const memberOptions = ref<{ label: string; value: number }[]>([]);
const memberLoading = ref(false);
const memberNameMap = new Map<number, string>();
let searchTimer: ReturnType<typeof setTimeout> | undefined;

function userLabel(user: { id?: number; nickName?: string; username?: string }) {
  const name = user.nickName || user.username || `用户#${user.id}`;
  return user.username && user.username !== name ? `${name}（${user.username}）` : name;
}

async function loadUsers(keyword = '') {
  memberLoading.value = true;
  try {
    const pageData = await getUserPageApi({
      page: 1,
      pageSize: 20,
      ...(keyword ? { keyNo: keyword } : {}),
    });
    const opts = (pageData.records ?? [])
      .filter((user) => typeof user.id === 'number')
      .map((user) => {
        const id = user.id as number;
        memberNameMap.set(id, user.nickName || user.username || `用户#${id}`);
        return { label: userLabel(user), value: id };
      });
    // 保留已选中项，避免远程搜索后回显丢失
    const selected = memberOptions.value.filter((opt) => memberIds.value.includes(opt.value));
    memberOptions.value = [
      ...selected.filter((opt) => !opts.some((o) => o.value === opt.value)),
      ...opts,
    ];
  } finally {
    memberLoading.value = false;
  }
}

function handleUserSearch(value: string) {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => loadUsers(value.trim()), 300);
}

function resetForm() {
  editForm.id = undefined;
  editForm.code = '';
  editForm.name = '';
  editForm.orgId = undefined;
  editForm.status = 'ENABLE';
  memberIds.value = [];
  memberNameMap.clear();
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) {
      // 新增时预置成员候选项
      void loadUsers();
      return;
    }
    loading.value = true;
    try {
      const detail = await getTicketGroupDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code;
      editForm.name = detail.name;
      editForm.orgId = detail.orgId;
      editForm.status = detail.status ?? 'ENABLE';
      const members = detail.members ?? [];
      memberIds.value = members
        .map((m) => m.userId)
        .filter((v): v is number => typeof v === 'number');
      memberOptions.value = members
        .filter((m) => typeof m.userId === 'number')
        .map((m) => {
          const id2 = m.userId as number;
          memberNameMap.set(id2, m.userName || `用户#${id2}`);
          return { label: m.userName || `用户#${id2}`, value: id2 };
        });
    } catch {
      message.error('班组详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  if (!isEdit.value) {
    void loadUsers();
  }
});

async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const items: TicketGroupItemDTO[] = memberIds.value.map((userId) => {
      const item: TicketGroupItemDTO = { userId };
      const userName = memberNameMap.get(userId);
      if (userName) {
        item.userName = userName;
      }
      return item;
    });
    await upsertTicketGroupApi({
      code: editForm.code,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      name: editForm.name,
      orgId: editForm.orgId,
      status: editForm.status,
      items,
    });
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="班组说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>班组编码创建后不可修改。</li>
          <li>成员为全量覆盖：保存时以当前选择替换全部成员，一人可加入多个班组。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="班组编码" name="code">
        <Input v-model:value="editForm.code" :disabled="isEdit" placeholder="请输入班组编码" />
      </Form.Item>
      <Form.Item label="班组名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入班组名称" />
      </Form.Item>
      <Form.Item label="归属部门ID" name="orgId">
        <InputNumber
          v-model:value="editForm.orgId"
          class="w-full"
          :min="1"
          placeholder="可选：uc 部门ID，留空表示纯自建班组"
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
      <Form.Item label="班组成员">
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
