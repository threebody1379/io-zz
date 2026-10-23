<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberPointRuleDirection,
  MemberPointRuleDTO,
  MemberPointRulePageQuery,
  MemberPointRuleType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getMemberPointRuleDirectionOptions,
  getMemberPointRulePageApi,
  getMemberPointRuleStatusOptions,
  getMemberPointRuleTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import MemberPointRuleDetail from './detail.vue';
import MemberPointRuleUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  direction?: MemberPointRuleDirection;
  name?: string;
  status?: EnableStatus;
  type?: MemberPointRuleType;
}>({
  code: undefined,
  name: undefined,
  direction: undefined,
  type: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberPointRuleDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const directionOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberPointRuleUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '规则编码', width: 200 },
  { dataIndex: 'name', key: 'name', title: '规则名称', width: 160 },
  { dataIndex: 'direction', key: 'direction', title: '积分方向', width: 110 },
  { dataIndex: 'type', key: 'type', title: '规则类型', width: 110 },
  { dataIndex: 'description', key: 'description', title: '规则说明', width: 220 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 160 },
];

function directionText(direction?: MemberPointRuleDirection) {
  return (
    directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-'
  );
}

function typeText(type?: MemberPointRuleType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, name, direction, type, status } = queryForm;
    const params: MemberPointRulePageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (code) params.code = code;
    if (name) params.name = name;
    if (direction) params.direction = direction;
    if (type) params.type = type;
    if (status) params.status = status;
    const pageData = await getMemberPointRulePageApi(params);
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
  queryForm.code = undefined;
  queryForm.name = undefined;
  queryForm.direction = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MemberPointRuleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MemberPointRuleDTO) {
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
  getMemberPointRuleDirectionOptions().then((options) => {
    directionOptions.value = options;
  });
  getMemberPointRuleTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getMemberPointRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="规则编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入规则编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="规则名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-44"
            placeholder="请输入规则名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="积分方向" name="direction">
          <Select
            v-model:value="queryForm.direction"
            allow-clear
            class="w-36"
            placeholder="请选择方向"
            :options="directionOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="规则类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        <Button type="primary" @click="openCreate">新增规则</Button>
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
          <template v-if="column.key === 'direction'">
            <Tag :color="record.direction === 'EARN' ? 'success' : 'error'">
              {{ directionText(record.direction) }}
            </Tag>
          </template>
          <template v-if="column.key === 'type'">
            {{ typeText(record.type) }}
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
              <Button size="small" type="link" @click="openDetail(record as MemberPointRuleDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as MemberPointRuleDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="积分规则详情" width="560px">
      <MemberPointRuleDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增积分规则' : '修改积分规则'"
      width="480px"
    >
      <MemberPointRuleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
