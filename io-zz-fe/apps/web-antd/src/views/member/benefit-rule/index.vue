<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  MemberBenefitGrantType,
  MemberBenefitRuleDTO,
  MemberBenefitRulePageQuery,
  MemberBenefitType,
  WebOption,
} from '#/api/member';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMemberBenefitRuleGrantTypeOptions,
  getMemberBenefitRulePageApi,
  getMemberBenefitRuleStatusOptions,
  getMemberBenefitRuleTypeOptions,
} from '#/api/member';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import MemberBenefitRuleDetail from './detail.vue';
import MemberBenefitRuleUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  grantType?: MemberBenefitGrantType;
  nameLike?: string;
  status?: EnableStatus;
  type?: MemberBenefitType;
}>({
  code: undefined,
  nameLike: undefined,
  type: undefined,
  grantType: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<MemberBenefitRuleDTO[]>([]);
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
const upsertRef = ref<InstanceType<typeof MemberBenefitRuleUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '规则编码', width: 200 },
  { dataIndex: 'name', key: 'name', title: '规则名称', width: 180 },
  { dataIndex: 'type', key: 'type', title: '权益类型', width: 120 },
  { dataIndex: 'grantType', key: 'grantType', title: '发放方式', width: 110 },
  { dataIndex: 'validDays', key: 'validDays', title: '有效天数', width: 110 },
  { dataIndex: 'useLimit', key: 'useLimit', title: '次数上限', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 160 },
];

function typeText(type?: MemberBenefitType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function grantTypeText(grantType?: MemberBenefitGrantType) {
  return (
    grantTypeOptions.value.find((item) => item.code === grantType)?.name ?? grantType ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 有效天数展示：0 或空表示长期有效 */
function validDaysText(validDays?: number) {
  return validDays && validDays > 0 ? `${validDays} 天` : '长期有效';
}

/** 次数上限展示：0 或空表示不限次数 */
function useLimitText(useLimit?: number) {
  return useLimit && useLimit > 0 ? `${useLimit} 次` : '不限次数';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, type, grantType, status } = queryForm;
    const params: MemberBenefitRulePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code;
    if (nameLike) params.nameLike = nameLike;
    if (type) params.type = type;
    if (grantType) params.grantType = grantType;
    if (status) params.status = status;
    const pageData = await getMemberBenefitRulePageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.type = undefined;
  queryForm.grantType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: MemberBenefitRuleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: MemberBenefitRuleDTO) {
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
  getMemberBenefitRuleTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getMemberBenefitRuleGrantTypeOptions().then((options) => {
    grantTypeOptions.value = options;
  });
  getMemberBenefitRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="规则编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入规则编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="规则名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="请输入规则名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="权益类型" name="type">
        <Select
          v-model:value="queryForm.type"
          allow-clear
          class="w-36"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="发放方式" name="grantType">
        <Select
          v-model:value="queryForm.grantType"
          allow-clear
          class="w-36"
          placeholder="请选择方式"
          :options="grantTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增权益规则</Button>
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
        :scroll="{ x: 1200 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            <Tag color="blue">{{ typeText(record.type) }}</Tag>
          </template>
          <template v-if="column.key === 'grantType'">
            {{ grantTypeText(record.grantType) }}
          </template>
          <template v-if="column.key === 'validDays'">
            {{ validDaysText(record.validDays) }}
          </template>
          <template v-if="column.key === 'useLimit'">
            {{ useLimitText(record.useLimit) }}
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
                @click="openDetail(record as MemberBenefitRuleDTO)"
              >
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as MemberBenefitRuleDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer v-model:open="detailOpen" placement="right" title="权益规则详情" width="560px">
      <MemberBenefitRuleDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增权益规则' : '修改权益规则'"
      width="600px"
    >
      <MemberBenefitRuleUpsert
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
