<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  GenderType,
  OrgTreeNode,
  UserDTO,
  UserExportQuery,
  UserPageQuery,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import {
  Button,
  Card,
  Col,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  message,
  Modal,
  Row,
  Select,
  Space,
  Spin,
  Table,
  Tag,
  Tree,
} from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  GENDER_OPTIONS,
  exportUserApi,
  getOrgTreeApi,
  getUserGenderOptions,
  getUserPageApi,
  inviteRegisterApi,
  upsertUserApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import UserAssignRole from './assign-role.vue';
import UserDetail from './detail.vue';
import UserUpsert from './upsert.vue';
import RawPasswordModal from './raw-password-modal.vue';
import InvitationModal from './invitation-modal.vue';

/** 查询表单 */
const queryForm = reactive<{
  gender?: GenderType;
  nickName?: string;
  phone?: string;
  status?: EnableStatus;
  username?: string;
}>({
  gender: undefined,
  nickName: undefined,
  phone: undefined,
  status: undefined,
  username: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<UserDTO[]>([]);
const total = ref(0);

/** ---------- 左侧组织机构树 ---------- */
const orgLoading = ref(false);
const orgTree = ref<OrgTreeNode[]>([]);
/** 展开的节点 ID（默认全部展开） */
const expandedOrgKeys = ref<number[]>([]);
/** 当前选中的机构 ID，undefined 表示查看全部用户 */
const selectedOrgId = ref<number>();
/** 当前选中机构名称（卡片 extra 展示用） */
const selectedOrgName = ref<string>();

/** 性别下拉选项（web-options 优先，内置字典兜底） */
const genderOptions = ref<WebOption[]>([...GENDER_OPTIONS]);

/** 组织树节点 key 映射（字段对齐 OrgTreeNode） */
const orgTreeFieldNames = { children: 'children', key: 'id', title: 'name' };

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 性别 → 文本 */
function genderText(gender?: GenderType) {
  return (
    genderOptions.value.find((item) => item.code === gender)?.name ??
    gender ??
    '-'
  );
}

/** 收集整棵树的所有节点 ID */
function collectIds(nodes: OrgTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: OrgTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

/** 根据 ID 查找机构名 */
function findOrgName(nodes: OrgTreeNode[], id: number): string | undefined {
  for (const node of nodes) {
    if (node.id === id) {
      return node.name;
    }
    if (node.children?.length) {
      const name = findOrgName(node.children, id);
      if (name) {
        return name;
      }
    }
  }
  return undefined;
}

/** 加载左侧机构树 */
async function loadOrgTree() {
  orgLoading.value = true;
  try {
    orgTree.value = await getOrgTreeApi();
    expandedOrgKeys.value = collectIds(orgTree.value);
  } finally {
    orgLoading.value = false;
  }
}

/** 展开/收起变化 */
function handleOrgExpand(keys: readonly (number | string)[]) {
  expandedOrgKeys.value = keys.map(Number);
}

/**
 * 点击机构树节点
 * @description 选中某机构后，用户列表以该机构过滤（orgId: 机构.id，直属部门精确匹配）；
 * 取消选中则回到全部用户
 */
function handleOrgSelect(keys: (number | string)[]) {
  const id = keys.length ? Number(keys[0]) : undefined;
  selectOrg(id);
}

/** 切换过滤机构（undefined 表示全部用户） */
async function selectOrg(id?: number) {
  selectedOrgId.value = id;
  selectedOrgName.value =
    id === undefined ? undefined : (findOrgName(orgTree.value, id) ?? '');
  pager.current = 1;
  await loadUsers();
}

/**
 * 收集查询条件（列表分页与导出共用）
 * @description uc-server 空字符串/空数组会触发参数校验失败，仅传有值字段；
 * 机构树联动：单部门模型下按选中机构 ID 精确过滤直属部门
 */
function buildFilterParams(): Omit<UserExportQuery, 'needOrg'> {
  const { gender, nickName, phone, status, username } = queryForm;
  const params: Omit<UserExportQuery, 'needOrg'> = { needRoles: true };
  if (username) {
    params.username = username;
  }
  if (nickName) {
    params.nickName = nickName;
  }
  if (phone) {
    params.phone = phone;
  }
  if (gender) {
    params.gender = gender;
  }
  if (status) {
    params.status = status;
  }
  if (selectedOrgId.value !== undefined) {
    params.orgId = selectedOrgId.value;
  }
  return params;
}

/** 加载用户列表 */
async function loadUsers() {
  loading.value = true;
  try {
    const params: UserPageQuery = {
      ...buildFilterParams(),
      page: pager.current,
      pageSize: pager.pageSize,
    };

    const pageData = await getUserPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** ---------- 导出 ---------- */
/** 导出提交中 */
const exporting = ref(false);

/**
 * 导出用户（Excel）
 * @description 沿用当前查询条件与机构范围，调用 POST /uc/user/export 下载文件流；
 * 导出为全量数据，不受分页影响
 */
async function handleExport() {
  exporting.value = true;
  try {
    await exportUserApi({
      ...buildFilterParams(),
      needOrg: true,
      needPosts: true,
    });
    message.success('请稍后到下载中心查看');
  } catch {
    // 错误提示由请求层拦截器统一处理
  } finally {
    exporting.value = false;
  }
}

/** 查询 */
function handleSearch() {
  pager.current = 1;
  loadUsers();
}

/** 重置 */
function handleReset() {
  queryForm.username = undefined;
  queryForm.nickName = undefined;
  queryForm.phone = undefined;
  queryForm.gender = undefined;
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

/** ---------- 新增/编辑/详情 ---------- */
/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 新增/编辑抽屉 */
const upsertOpen = ref(false);
/** 编辑时的用户 ID，undefined 表示新增 */
const upsertId = ref<number>();

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开编辑抽屉 */
function openEdit(row: UserDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** ---------- 邀请注册 ---------- */
/** 邀请注册提交中 */
const inviting = ref(false);
/** 邀请码弹窗开关 */
const invitationOpen = ref(false);
/** 邀请码 */
const invitationCode = ref('');
/** 邀请码过期时间（ISO 字符串） */
const invitationExpire = ref('');
/** 邀请短链（注册地址） */
const invitationShortUrl = ref('');
/** 邀请短链过期时间（ISO 字符串，可能为 null 表示长期有效） */
const invitationShortUrlExpire = ref<string | null>(null);

/** 邀请注册：调用 /uc/user/register/invitation（请求体 {}），由后端生成邀请 */
async function handleInviteRegister() {
  inviting.value = true;
  try {
    const resp = await inviteRegisterApi();
    invitationCode.value = resp.invitationCode ?? '';
    invitationExpire.value = resp.expireTime ?? '';
    invitationShortUrl.value = resp.shortUrl ?? '';
    invitationShortUrlExpire.value = resp.shortUrlExpireTime ?? null;
    invitationOpen.value = true;
  } catch {
    // 错误提示由请求层拦截器统一处理
  } finally {
    inviting.value = false;
  }
}

/** ---------- 分配角色抽屉 ---------- */
/** 分配角色的用户 ID */
const assignRoleId = ref<number>();
/** 抽屉标题展示的用户名 */
const assignRoleName = ref<string>();
/** 分配角色抽屉开关 */
const assignRoleOpen = ref(false);

/** 打开分配角色抽屉 */
function openAssignRole(row: UserDTO) {
  assignRoleId.value = row.id;
  assignRoleName.value = row.username;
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
function openResetPwd(row: UserDTO) {
  resetPwdId.value = row.id;
  resetPwdName.value = row.username;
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
    const result = await upsertUserApi({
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
function openDetail(row: UserDTO) {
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
const upsertRef = ref<InstanceType<typeof UserUpsert>>();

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

/** 所属机构列展示：orgId → 左侧机构树映射机构名 */
function orgName(record: UserDTO): string {
  if (record.orgId === undefined || record.orgId === null) {
    return '-';
  }
  return findOrgName(orgTree.value, record.orgId) ?? `#${record.orgId}`;
}

/** 角色名称列展示 */
function roleNames(record: UserDTO): string {
  const names = record.roles?.map((item) => item.name).filter(Boolean);
  return names?.length ? names.join('、') : '-';
}

/** 列表列定义 */
const columns: TableColumnsType<UserDTO> = [
  { dataIndex: 'username', key: 'username', title: '用户名', width: 140 },
  { dataIndex: 'nickName', key: 'nickName', title: '昵称', width: 130 },
  { dataIndex: 'gender', key: 'gender', title: '性别', width: 80 },
  { dataIndex: 'phone', key: 'phone', title: '手机号', width: 130 },
  {
    dataIndex: 'email',
    key: 'email',
    title: '邮箱',
    width: 200,
    ellipsis: true,
  },
  {
    dataIndex: 'orgId',
    key: 'orgId',
    title: '所属机构',
    width: 160,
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
  loadOrgTree();
  // 性别字典走 web-options 缓存，内部含内置兜底，不会抛错
  getUserGenderOptions().then((options) => {
    genderOptions.value = options;
  });
});
</script>

<template>
  <div class="h-full p-4">
    <Row :gutter="16" class="h-full">
      <!-- 左侧组织机构树 -->
      <Col :span="6" class="h-full">
        <Card class="h-full" title="组织机构">
          <template #extra>
            <Button
              v-if="selectedOrgId !== undefined"
              size="small"
              type="link"
              @click="selectOrg(undefined)"
            >
              查看全部
            </Button>
          </template>
          <Spin :spinning="orgLoading">
            <Tree
              v-if="orgTree.length"
              :block-node="true"
              :expanded-keys="expandedOrgKeys"
              :field-names="orgTreeFieldNames"
              :selected-keys="
                selectedOrgId === undefined ? [] : [selectedOrgId]
              "
              :tree-data="orgTree"
              @expand="handleOrgExpand"
              @select="handleOrgSelect"
            />
          </Spin>
        </Card>
      </Col>

      <!-- 右侧用户列表 -->
      <Col :span="18" class="h-full">
        <Card class="h-full" title="用户列表">
          <template #extra>
            <span class="text-text-tertiary">
              当前范围：
              {{
                selectedOrgId === undefined
                  ? '全部用户'
                  : (selectedOrgName ?? '-')
              }}
            </span>
          </template>

          <!-- 查询区 -->
          <Form
            class="mb-4 flex flex-wrap gap-3"
            layout="inline"
            :model="queryForm"
          >
            <Form.Item label="用户名" name="username">
              <Input
                v-model:value="queryForm.username"
                allow-clear
                class="w-44"
                placeholder="请输入用户名"
                @press-enter="handleSearch"
              />
            </Form.Item>
            <Form.Item label="昵称" name="nickName">
              <Input
                v-model:value="queryForm.nickName"
                allow-clear
                class="w-44"
                placeholder="请输入昵称"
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
            <Form.Item label="性别" name="gender">
              <Select
                v-model:value="queryForm.gender"
                allow-clear
                class="w-28"
                placeholder="请选择性别"
                :options="
                  genderOptions.map((item) => ({
                    label: item.name,
                    value: item.code,
                  }))
                "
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
            <Form.Item>
              <Space>
                <Button type="primary" @click="handleSearch">查询</Button>
                <Button @click="handleReset">重置</Button>
              </Space>
            </Form.Item>
          </Form>

          <!-- 表头新增 -->
          <div class="mb-3 flex justify-end gap-2">
            <Button :loading="exporting" @click="handleExport">导出</Button>
            <Button :loading="inviting" @click="handleInviteRegister"
              >邀请注册</Button
            >
            <Button type="primary" @click="openCreate">新增用户</Button>
          </div>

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
            :scroll="{ x: 1620 }"
            @change="handleTableChange"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'gender'">
                {{ genderText((record as UserDTO).gender) }}
              </template>
              <template v-if="column.key === 'orgId'">
                {{ orgName(record as UserDTO) }}
              </template>
              <template v-if="column.key === 'roles'">
                {{ roleNames(record as UserDTO) }}
              </template>
              <template v-if="column.key === 'status'">
                <Tag
                  :color="
                    (record as UserDTO).status === 'ENABLE'
                      ? 'success'
                      : 'error'
                  "
                >
                  {{ statusText((record as UserDTO).status) }}
                </Tag>
              </template>
              <template v-if="column.key === 'createTime'">
                {{ formatDateTime((record as UserDTO).createTime) }}
              </template>
              <template v-if="column.key === 'operation'">
                <Space size="small">
                  <Button
                    size="small"
                    type="link"
                    @click="openDetail(record as UserDTO)"
                  >
                    详情
                  </Button>
                  <Dropdown>
                    <Button size="small" type="link">更多</Button>
                    <template #overlay>
                      <Menu>
                        <Menu.Item
                          key="edit"
                          @click="openEdit(record as UserDTO)"
                        >
                          编辑
                        </Menu.Item>
                        <Menu.Item
                          key="assignRole"
                          @click="openAssignRole(record as UserDTO)"
                        >
                          分配角色
                        </Menu.Item>
                        <Menu.Item
                          key="resetPwd"
                          @click="openResetPwd(record as UserDTO)"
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
        </Card>
      </Col>
    </Row>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="用户详情"
      width="620px"
    >
      <UserDetail :id="detailId" />
      <template #footer>
        <Space wrap>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">编辑</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增用户' : '修改用户'"
      width="560px"
    >
      <UserUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @raw-password="handleUpsertRawPassword"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel"
            >取消</Button
          >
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
      <UserAssignRole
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

    <!-- 邀请注册结果（邀请码 + 短链 + 有效期） -->
    <InvitationModal
      v-model:open="invitationOpen"
      :invitation-code="invitationCode"
      :expire-time="invitationExpire"
      :short-url="invitationShortUrl"
      :short-url-expire-time="invitationShortUrlExpire"
    />
  </div>
</template>
