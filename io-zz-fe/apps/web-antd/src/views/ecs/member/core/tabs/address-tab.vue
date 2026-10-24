<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberAddressDTO,
  MemberAddressPageQuery,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { getMemberAddressPageApi, getMemberAddressStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

import MemberAddressDetail from '../../address/detail.vue';
import MemberAddressUpsert from '../../address/upsert.vue';

const props = defineProps<{
  /** 会员ID（详情内嵌 Tab，会员固定） */
  memberId: number;
}>();

/** 查询表单（会员固定，仅收货人/状态可筛） */
const queryForm = reactive<{
  receiverName?: string;
  status?: EnableStatus;
}>({
  receiverName: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 5 });

const loading = ref(false);
const records = ref<MemberAddressDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof MemberAddressUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  {
    dataIndex: 'receiverName',
    key: 'receiverName',
    title: '收货人',
    width: 100,
  },
  {
    dataIndex: 'receiverPhone',
    key: 'receiverPhone',
    title: '收货电话',
    width: 130,
  },
  { dataIndex: 'region', key: 'region', title: '省市区', width: 180 },
  { dataIndex: 'detail', key: 'detail', title: '详细地址', width: 200 },
  { dataIndex: 'features', key: 'features', title: '默认', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 省市区镇拼接 */
function regionText(record: MemberAddressDTO) {
  return (
    [record.province, record.city, record.district, record.town]
      .filter(Boolean)
      .join(' / ') || '-'
  );
}

/** 是否默认地址（特性位展开包含 DEFAULT） */
function isDefault(record: MemberAddressDTO) {
  return record.features?.includes('DEFAULT') ?? false;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { receiverName, status } = queryForm;
    const params: MemberAddressPageQuery = {
      memberId: props.memberId,
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (receiverName) params.receiverName = receiverName;
    if (status) params.status = status;
    const pageData = await getMemberAddressPageApi(params);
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
  queryForm.receiverName = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 5;
  loadData();
}

function openDetail(row: MemberAddressDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MemberAddressDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

watch(
  () => props.memberId,
  () => {
    pager.current = 1;
    loadData();
  },
  { immediate: true },
);

getMemberAddressStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <div>
    <div class="mb-3 flex flex-wrap items-center justify-between gap-3">
      <Form class="flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="收货人" name="receiverName">
          <Input
            v-model:value="queryForm.receiverName"
            allow-clear
            class="w-36"
            placeholder="请输入收货人"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-32"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({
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
      <Button type="primary" @click="openCreate">新增地址</Button>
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
      :scroll="{ x: 980 }"
      row-key="id"
      size="small"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'region'">
          {{ regionText(record as MemberAddressDTO) }}
        </template>
        <template v-if="column.key === 'features'">
          <Tag v-if="isDefault(record as MemberAddressDTO)" color="gold"
            >默认</Tag
          >
          <span v-else>-</span>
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
            <Button
              size="small"
              type="link"
              @click="openDetail(record as MemberAddressDTO)"
            >
              详情
            </Button>
            <Button
              size="small"
              type="link"
              @click="openEdit(record as MemberAddressDTO)"
            >
              修改
            </Button>
          </Space>
        </template>
      </template>
    </Table>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="地址详情"
      width="480px"
    >
      <MemberAddressDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增地址' : '修改地址'"
      width="480px"
    >
      <MemberAddressUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :member-id="memberId"
        @success="
          () => {
            upsertOpen = false;
            loadData();
          }
        "
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="upsertOpen = false">取消</Button>
          <Button type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>
