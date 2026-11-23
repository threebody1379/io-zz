<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, AccountDTO, AccountPageQuery } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getAccountPageApi,
  upsertAccountApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import AccountAssignRole from './assign-role.vue';
import AccountDetail from './detail.vue';
import RawPasswordModal from './raw-password-modal.vue';
import AccountUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  phone?: string;
  status?: EnableStatus;
  accountName?: string;
}>({
  phone: undefined,
  status: undefined,
  accountName: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<AccountDTO[]>([]);
const total = ref(0);

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/**
 * 收集查询条件
 * @description 仅下发账号本体字段；空字符串不传，避免后端参数校验失败
 */
function buildFilterParams(): AccountPageQuery {
  const { phone, status, accountName } = queryForm;
  const params: AccountPageQuery = { needRoles: true };
  if (accountName) {
    params.accountName = accountName;
  }
  if (phone) {
    params.phone = phone;
  }
  if (status) {
    params.status = status;
  }
  return params;
}

/** 加载用户列表 */
async function loadUsers() {
  loading.value = true;
  try {
    const params: AccountPageQuery = {
      ...buildFilterParams(),
      page: pager.current,
      pageSize: pager.pageSize,
    };

    const pageData = await getAccountPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** 查询 */
function handleSearch() {
  pager.current = 1;
  loadUsers();
}

/** 重置 */
function handleReset() {
  queryForm.accountName = undefined;
  queryForm.phone = undefined;
  queryForm.status = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadUsers();
}

/** ---------- 创建/编辑/详情 ---------- */
/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 表单抽屉 */
const upsertOpen = ref(false);
/** 编辑时的账号 ID；undefined 表示创建账号 */
const upsertId = ref<number>();

/** 打开创建账号抽屉：从主数据人员档案选择人员，并指定所属应用 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开编辑抽屉 */
function openEdit(row: AccountDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** ---------- 分配角色抽屉 ---------- */
/** 分配角色的用户 ID */
const assignRoleId = ref<number>();
/** 抽屉标题展示的用户名 */
const assignRoleName = ref<string>();
/** 分配角色抽屉开关 */
const assignRoleOpen = ref(false);

/** 打开分配角色抽屉 */
function openAssignRole(row: AccountDTO) {
  assignRoleId.value = row.id;
  assignRoleName.value = row.accountName;
  assignRoleOpen.value = true;
}

/** 分配角色保存成功：关闭抽屉并刷新列表 */
function handleAssignRoleSuccess() {
  assignRoleOpen.value = false;
  loadUsers();
}

/** ---------- 重置密码（复用 /user/upsert，仅传 id，由后端生成新密码） ---------- */
/** 重置密码弹窗开关 */
const resetPwdOpen = ref(false);
/** 重置密码目标用户 ID */
const resetPwdId = ref<number>();
/** 重置密码目标用户名（弹窗标题展示） */
const resetPwdName = ref('');
/** 重置密码提交中 */
const resetPwdSaving = ref(false);

/** 一次性初始/重置密码（后端返回 rawPassword 时暂存，用于弹窗提示） */
const rawPassword = ref('');
/** 初始密码提示弹窗开关 */
const rawPasswordOpen = ref(false);

/** 打开重置密码弹窗 */
function openResetPwd(row: AccountDTO) {
  resetPwdId.value = row.id;
  resetPwdName.value = row.accountName;
  resetPwdOpen.value = true;
}

/** 确认重置密码：复用 upsert 接口，仅传 id，由后端生成新密码（rawPassword 一次性回显） */
async function handleResetPwdOk() {
  if (resetPwdId.value === undefined) {
    return;
  }
  resetPwdSaving.value = true;
  try {
    // 不传 password：后端生成新密码并通过 rawPassword 一次性回显，前端仅展示一次；
    // resetPassword=true 标记本次为重置密码
    const result = await upsertAccountApi({
      id: resetPwdId.value,
      resetPassword: true,
    });
    resetPwdOpen.value = false;
    message.success('密码重置成功');
    // 后端回显一次性 rawPassword 时，提示用户妥善转交
    if (result.rawPassword) {
      rawPassword.value = result.rawPassword;
      rawPasswordOpen.value = true;
    }
    loadUsers();
  } finally {
    resetPwdSaving.value = false;
  }
}

/** 打开详情抽屉 */
function openDetail(row: AccountDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 详情抽屉内发起编辑（先关闭详情，避免抽屉叠加） */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 新增/编辑保存成功：关闭抽屉并刷新列表 */
/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof AccountUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadUsers();
}

/** 新增/修改返回一次性明文密码（未显式传 password 时后端生成）：复用全局弹窗提示 */
function handleUpsertRawPassword(pw: string) {
  rawPassword.value = pw;
  rawPasswordOpen.value = true;
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

/** 角色名称列展示 */
function roleNames(record: AccountDTO): string {
  const names = record.roles?.map((item) => item.name).filter(Boolean);
  return names?.length ? names.join('、') : '-';
}

/** 列表列定义 */
const columns: TableColumnsType<AccountDTO> = [
  { dataIndex: 'accountName', key: 'accountName', title: '用户名', width: 140 },
  { dataIndex: 'phone', key: 'phone', title: '手机号', width: 130 },
  {
    dataIndex: 'email',
    key: 'email',
    title: '邮箱',
    width: 200,
    ellipsis: true,
  },
  {
    dataIndex: 'roles',
    key: 'roles',
    title: '角色',
    width: 200,
    ellipsis: true,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 140,
  },
];

onMounted(() => {
  loadUsers();
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="用户名" name="accountName">
        <Input
          v-model:value="queryForm.accountName"
          allow-clear
          class="w-44"
          placeholder="请输入用户名"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="手机号" name="phone">
        <Input
          v-model:value="queryForm.phone"
          allow-clear
          class="w-44"
          placeholder="请输入手机号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-28"
          placeholder="请选择状态"
          :options="
            ENABLE_STATUS_OPTIONS.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">创建账号</Button>
      </template>

      <!-- 数据表格 -->
      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        :row-key="(record) => record.id"
        :scroll="{ x: 1100 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'roles'">
            {{ roleNames(record as AccountDTO) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as AccountDTO).status === 'ENABLE'
                  ? 'success'
                  : 'error'
              "
            >
              {{ statusText((record as AccountDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as AccountDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as AccountDTO)"
              >
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item
                      key="edit"
                      @click="openEdit(record as AccountDTO)"
                    >
                      编辑
                    </Menu.Item>
                    <Menu.Item
                      key="assignRole"
                      @click="openAssignRole(record as AccountDTO)"
                    >
                      分配角色
                    </Menu.Item>
                    <Menu.Item
                      key="resetPwd"
                      @click="openResetPwd(record as AccountDTO)"
                    >
                      重置密码
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="用户详情"
      width="620px"
    >
      <AccountDetail :id="detailId" />
      <template #footer>
        <Space wrap>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">编辑</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 创建/修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '创建账号' : '修改用户'"
      width="560px"
    >
      <AccountUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @raw-password="handleUpsertRawPassword"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">
取消
</Button>
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 分配角色抽屉（仅调整角色，保存后整体替换） -->
    <Drawer
      v-model:open="assignRoleOpen"
      destroy-on-close
      placement="right"
      :title="assignRoleName ? `分配角色 - ${assignRoleName}` : '分配角色'"
      width="620px"
    >
      <AccountAssignRole
        :id="assignRoleId"
        @cancel="assignRoleOpen = false"
        @success="handleAssignRoleSuccess"
      />
    </Drawer>

    <!-- 重置密码（复用 /user/upsert，仅传 id，由后端生成新密码） -->
    <Modal
      v-model:open="resetPwdOpen"
      :confirm-loading="resetPwdSaving"
      ok-text="重置"
      title="重置密码"
      @ok="handleResetPwdOk"
    >
      <p class="text-sm text-muted-foreground">
        确认重置 <b>{{ resetPwdName }}</b> 的登录密码？系统将生成新密码，
        <b>仅一次性展示</b>，请妥善转交用户本人。
      </p>
    </Modal>

    <!-- 一次性初始/重置密码提示 -->
    <RawPasswordModal v-model:open="rawPasswordOpen" :password="rawPassword" />

  </Page>
</template>
