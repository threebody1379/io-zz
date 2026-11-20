<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AgreementDTO,
  AgreementSignRecordDTO,
  AgreementSignRecordPageQuery,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Button, Form, Input, Select, Space, Table } from 'ant-design-vue';

import {
  getAgreementListApi,
  getAgreementSignRecordPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import SignRecordDetail from './sign-record-detail.vue';

const props = defineProps<{
  /** 由协议列表行传入时默认按该协议过滤 */
  agreementId?: number;
}>();

/** 查询表单 */
const queryForm = reactive<{
  agreementId?: number;
  accountName?: string;
}>({
  agreementId: props.agreementId,
  accountName: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<AgreementSignRecordDTO[]>([]);
const total = ref(0);

/** 协议候选 */
const agreementOptions = ref<{ label: string; value: number }[]>([]);
const agreementNameMap = ref<Map<number, string>>(new Map());

/** 详情视图：有值时在同一抽屉内切换为签署记录详情 */
const detailId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'agreementId', key: 'agreementId', title: '协议', width: 180 },
  { dataIndex: 'accountName', key: 'accountName', title: '签署用户', width: 130 },
  { dataIndex: 'signOs', key: 'signOs', title: '签署平台', width: 120 },
  { dataIndex: 'signVersion', key: 'signVersion', title: '客户端版本', width: 130 },
  { dataIndex: 'signIp', key: 'signIp', title: '签署 IP', width: 140 },
  { dataIndex: 'signFingerprint', key: 'signFingerprint', title: '设备指纹', width: 150 },
  { dataIndex: 'createTime', key: 'createTime', title: '签署时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 90 },
];

function agreementText(agreementId: number) {
  return agreementNameMap.value.get(agreementId) ?? `#${agreementId}`;
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { agreementId, accountName } = queryForm;
    const params: AgreementSignRecordPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (agreementId) params.agreementId = agreementId;
    if (accountName) params.accountName = accountName;
    const pageData = await getAgreementSignRecordPageApi(params);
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
  queryForm.agreementId = props.agreementId;
  queryForm.accountName = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: AgreementSignRecordDTO) {
  detailId.value = row.id;
}

onMounted(() => {
  loadData();
  getAgreementListApi({})
    .then((agreements: AgreementDTO[]) => {
      agreementOptions.value = agreements.map((item) => ({
        label: `${item.name}（${item.version}）`,
        value: item.id,
      }));
      agreementNameMap.value = new Map(
        agreements.map((item) => [item.id, item.name]),
      );
    })
    .catch(() => {
      agreementOptions.value = [];
    });
});
</script>

<template>
  <div v-if="detailId === undefined">
    <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
      <Form.Item label="协议" name="agreementId">
        <Select
          v-model:value="queryForm.agreementId"
          allow-clear
          class="w-56"
          placeholder="请选择协议"
          :options="agreementOptions"
        />
      </Form.Item>
      <Form.Item label="签署用户" name="accountName">
        <Input
          v-model:value="queryForm.accountName"
          allow-clear
          class="w-44"
          placeholder="请输入用户名"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item>
        <Space>
          <Button type="primary" @click="handleSearch">查询</Button>
          <Button @click="handleReset">重置</Button>
        </Space>
      </Form.Item>
    </Form>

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
      :scroll="{ x: 1120 }"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'agreementId'">
          {{ agreementText((record as AgreementSignRecordDTO).agreementId) }}
        </template>
        <template v-if="column.key === 'createTime'">
          {{ formatDateTime(record.createTime) }}
        </template>
        <template v-if="column.key === 'operation'">
          <Button size="small" type="link" @click="openDetail(record as AgreementSignRecordDTO)">
            详情
          </Button>
        </template>
      </template>
    </Table>
  </div>

  <div v-else>
    <Button class="mb-3 -ml-3" type="link" @click="detailId = undefined">
      返回列表
    </Button>
    <SignRecordDetail :id="detailId" />
  </div>
</template>
