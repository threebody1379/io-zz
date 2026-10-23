<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberDTO,
  MemberPageQuery,
  MemberSource,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getMemberPageApi,
  getMemberSourceOptions,
  getMemberStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import MemberDetail from './detail.vue';
import MemberUpsert from './upsert.vue';

const router = useRouter();

/** 查询表单 */
const queryForm = reactive<{
  nicknameLike?: string;
  phone?: string;
  source?: MemberSource;
  status?: EnableStatus;
}>({
  nicknameLike: undefined,
  phone: undefined,
  source: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'nickname', key: 'nickname', title: '昵称', width: 140 },
  { dataIndex: 'phone', key: 'phone', title: '手机号', width: 140 },
  { dataIndex: 'birthday', key: 'birthday', title: '生日', width: 130 },
  { dataIndex: 'source', key: 'source', title: '来源', width: 100 },
  { dataIndex: 'tags', key: 'tags', title: '标签', width: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 220 },
];

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function sourceText(source?: MemberSource) {
  return sourceOptions.value.find((item) => item.code === source)?.name ?? source ?? '-';
}

/** 跳转会员主表下挂载的子页面（携带会员ID过滤） */
function goMemberSubPage(
  sub: 'account' | 'address' | 'invoice' | 'points',
  memberId: number,
) {
  router.push({ path: `/ecs/member/${sub}`, query: { memberId: String(memberId) } });
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { nicknameLike, phone, source, status } = queryForm;
    const params: MemberPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (nicknameLike) params.nicknameLike = nicknameLike;
    if (phone) params.phone = phone;
    if (source) params.source = source;
    if (status) params.status = status;
    const pageData = await getMemberPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.nicknameLike = undefined;
  queryForm.phone = undefined;
  queryForm.source = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MemberDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MemberDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getMemberStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMemberSourceOptions().then((options) => {
    sourceOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="昵称" name="nicknameLike">
          <Input
            v-model:value="queryForm.nicknameLike"
            allow-clear
            class="w-48"
            placeholder="请输入昵称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="手机号" name="phone">
          <Input
            v-model:value="queryForm.phone"
            allow-clear
            class="w-48"
            placeholder="请输入手机号"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="来源" name="source">
          <Select
            v-model:value="queryForm.source"
            allow-clear
            class="w-40"
            placeholder="请选择来源"
            :options="sourceOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增会员</Button>
      </div>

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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'source'">
            {{ sourceText(record.source) }}
          </template>
          <template v-if="column.key === 'tags'">
            <span v-if="!record.tags?.length">-</span>
            <span v-else class="flex flex-wrap items-center gap-1">
              <Tag v-for="tag in record.tags" :key="tag">{{ tag }}</Tag>
            </span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as MemberDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as MemberDTO)">修改</Button>
              <Dropdown>
                <Button size="small" type="link">会员数据</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="account" @click="goMemberSubPage('account', record.id)">
                      账户
                    </Menu.Item>
                    <Menu.Item key="points" @click="goMemberSubPage('points', record.id)">
                      积分
                    </Menu.Item>
                    <Menu.Item key="address" @click="goMemberSubPage('address', record.id)">
                      地址
                    </Menu.Item>
                    <Menu.Item key="invoice" @click="goMemberSubPage('invoice', record.id)">
                      发票
                    </Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="会员详情" width="560px">
      <MemberDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增会员' : '修改会员'"
      width="480px"
    >
      <MemberUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
