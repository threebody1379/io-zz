<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  CouponGrantType,
  CouponTemplateDTO,
  CouponTemplatePageQuery,
  CouponTemplateType,
  EnableStatus,
  WebOption,
} from '#/api/member';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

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

import {
  getCouponGrantTypeOptions,
  getCouponTemplatePageApi,
  getCouponTemplateStatusOptions,
  getCouponTemplateTypeOptions,
} from '#/api/member';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import CouponTemplateDetail from './detail.vue';
import CouponTemplateUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  grantType?: CouponGrantType;
  name?: string;
  status?: EnableStatus;
  type?: CouponTemplateType;
}>({
  code: undefined,
  grantType: undefined,
  name: undefined,
  status: undefined,
  type: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<CouponTemplateDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const typeOptions = ref<WebOption[]>([]);
const grantTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof CouponTemplateUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '模板编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '模板名称', width: 180 },
  { dataIndex: 'type', key: 'type', title: '券类型', width: 110 },
  { dataIndex: 'grantType', key: 'grantType', title: '发放方式', width: 120 },
  { dataIndex: 'issueCount', key: 'issueCount', title: '发行量', width: 120 },
  {
    dataIndex: 'perMemberLimit',
    key: 'perMemberLimit',
    title: '每人限领',
    width: 100,
  },
  { dataIndex: 'validDays', key: 'validDays', title: '有效天数', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 160,
  },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: CouponTemplateType) {
  return optionText(typeOptions.value, type);
}

function grantTypeText(grantType?: CouponGrantType) {
  return optionText(grantTypeOptions.value, grantType);
}

/** 发行进度：已发放 / 发行总量，0 表示不限 */
function issueCountText(row: CouponTemplateDTO) {
  const totalCount = row.totalCount ?? 0;
  const issuedCount = row.issuedCount ?? 0;
  return totalCount > 0
    ? `${issuedCount} / ${totalCount}`
    : `${issuedCount} / 不限`;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, name, type, grantType, status } = queryForm;
    const params: CouponTemplatePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code;
    if (name) params.name = name;
    if (type) params.type = type;
    if (grantType) params.grantType = grantType;
    if (status) params.status = status;
    const pageData = await getCouponTemplatePageApi(params);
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
  queryForm.type = undefined;
  queryForm.grantType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: CouponTemplateDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: CouponTemplateDTO) {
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
  getCouponTemplateTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getCouponGrantTypeOptions().then((options) => {
    grantTypeOptions.value = options;
  });
  getCouponTemplateStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <div class="text-sm text-text-tertiary">
          券参数按类型存于配置 JSON；模板编码与已发放数量由后端维护。
        </div>
      </template>
      <Form.Item label="模板编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-40"
          placeholder="请输入模板编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="模板名称" name="name">
        <Input
          v-model:value="queryForm.name"
          allow-clear
          class="w-44"
          placeholder="请输入模板名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="券类型" name="type">
        <Select
          v-model:value="queryForm.type"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="发放方式" name="grantType">
        <Select
          v-model:value="queryForm.grantType"
          allow-clear
          class="w-36"
          placeholder="请选择方式"
          :options="
            grantTypeOptions.map((item) => ({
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增模板</Button>
      </template>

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
        :scroll="{ x: 1440 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeText(record.type) }}
          </template>
          <template v-if="column.key === 'grantType'">
            {{ grantTypeText(record.grantType) }}
          </template>
          <template v-if="column.key === 'issueCount'">
            {{ issueCountText(record as CouponTemplateDTO) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ optionText(statusOptions, record.status) }}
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
                @click="openDetail(record as CouponTemplateDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as CouponTemplateDTO)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="优惠券模板详情"
      width="560px"
    >
      <CouponTemplateDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增优惠券模板' : '修改优惠券模板'"
      width="560px"
    >
      <CouponTemplateUpsert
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
