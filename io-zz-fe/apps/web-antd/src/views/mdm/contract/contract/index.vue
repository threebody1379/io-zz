<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ContractDTO,
  ContractNature,
  ContractPageQuery,
  ContractPartyBType,
  ContractType,
  EnableStatus,
  MdmOrgDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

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
  getContractNatureOptions,
  getContractPageApi,
  getContractPartyBTypeOptions,
  getContractStatusOptions,
  getContractTypeOptions,
  getMdmOrgListApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import ContractDetail from './detail.vue';
import ContractUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  contractNature?: ContractNature;
  contractType?: ContractType;
  keyword?: string;
  partyAOrgId?: number;
  partyBType?: ContractPartyBType;
  status?: EnableStatus;
}>({
  code: undefined,
  contractNature: undefined,
  contractType: undefined,
  keyword: undefined,
  partyAOrgId: undefined,
  partyBType: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<ContractDTO[]>([]);
const total = ref(0);

const typeOptions = ref<WebOption[]>([]);
const contractTypeOptions = ref<WebOption[]>([]);
const natureOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
/** 甲方候选：仅公司类型组织 */
const companyOrgs = ref<MdmOrgDTO[]>([]);

const companyOrgMap = computed(() =>
  new Map(companyOrgs.value.filter((item) => item.id !== undefined).map((item) => [item.id!, item.name])),
);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof ContractUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '合同编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '合同名称', minWidth: 200 },
  { dataIndex: 'contractType', key: 'contractType', title: '类型', width: 100 },
  { dataIndex: 'contractNature', key: 'contractNature', title: '性质', width: 110 },
  { dataIndex: 'originPdfUrl', key: 'originPdfUrl', title: '原始PDF', width: 100 },
  { dataIndex: 'partyAName', key: 'partyAName', title: '甲方', width: 160 },
  { dataIndex: 'partyBName', key: 'partyBName', title: '乙方', width: 160 },
  { dataIndex: 'signDate', key: 'signDate', title: '签订日期', width: 120 },
  { dataIndex: 'endDate', key: 'endDate', title: '到期日期', width: 120 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

function partyBTypeText(type?: ContractPartyBType) {
  return optionText(typeOptions.value, type);
}

/** 加载公司类型组织（失败不影响列表） */
async function loadCompanyOrgs() {
  try {
    companyOrgs.value = await getMdmOrgListApi({
      orgType: 'COMPANY',
      status: 'ENABLE',
      limitSize: 500,
    });
  } catch {
    companyOrgs.value = [];
  }
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, contractNature, contractType, keyword, partyAOrgId, partyBType, status } = queryForm;
    const params: ContractPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code?.trim()) params.code = code.trim();
    if (contractType) params.contractType = contractType;
    if (contractNature) params.contractNature = contractNature;
    if (keyword?.trim()) params.keyword = keyword.trim();
    if (partyAOrgId !== undefined) params.partyAOrgId = partyAOrgId;
    if (partyBType) params.partyBType = partyBType;
    if (status) params.status = status;
    const pageData = await getContractPageApi(params);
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
  queryForm.contractNature = undefined;
  queryForm.contractType = undefined;
  queryForm.keyword = undefined;
  queryForm.partyAOrgId = undefined;
  queryForm.partyBType = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: ContractDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: ContractDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  loadCompanyOrgs();
  getContractPartyBTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getContractTypeOptions().then((options) => {
    contractTypeOptions.value = options;
  });
  getContractNatureOptions().then((options) => {
    natureOptions.value = options;
  });
  getContractStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          关键字同时匹配合同编码 / 名称；甲方仅可选公司类型组织，乙方按供应商 / 客户分别引用主档。
        </span>
      </template>
      <Form.Item label="关键字" name="keyword">
        <Input
          v-model:value="queryForm.keyword"
          allow-clear
          class="w-56"
          placeholder="合同编码 / 名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="合同编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-48"
          placeholder="请输入合同编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="合同类型" name="contractType">
        <Select
          v-model:value="queryForm.contractType"
          allow-clear
          class="w-32"
          placeholder="请选择类型"
          :options="contractTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="合同性质" name="contractNature">
        <Select
          v-model:value="queryForm.contractNature"
          allow-clear
          class="w-32"
          placeholder="请选择性质"
          :options="natureOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="甲方" name="partyAOrgId">
        <Select
          v-model:value="queryForm.partyAOrgId"
          allow-clear
          class="w-48"
          placeholder="请选择甲方组织"
          :options="companyOrgs.map((item) => ({ label: item.name, value: item.id }))"
          show-search
          option-filter-prop="label"
        />
      </Form.Item>
      <Form.Item label="乙方类型" name="partyBType">
        <Select
          v-model:value="queryForm.partyBType"
          allow-clear
          class="w-32"
          placeholder="请选择类型"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增合同</Button>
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
        row-key="id"
        :scroll="{ x: 1660 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'contractType'">
            {{ optionText(contractTypeOptions, record.contractType) }}
          </template>
          <template v-if="column.key === 'contractNature'">
            {{ optionText(natureOptions, record.contractNature) }}
          </template>
          <template v-if="column.key === 'originPdfUrl'">
            <a v-if="record.originPdfUrl" :href="record.originPdfUrl" target="_blank">查看</a>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'partyAName'">
            {{ companyOrgMap.get(record.partyAOrgId) ?? record.partyAName ?? '-' }}
          </template>
          <template v-if="column.key === 'partyBName'">
            {{ record.partyBName || '-' }}
            <Tag v-if="record.partyBType" class="ml-1" color="blue">
              {{ partyBTypeText(record.partyBType) }}
            </Tag>
          </template>
          <template v-if="column.key === 'signDate' || column.key === 'endDate'">
            {{ record[column.key as string] || '-' }}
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
            <Space>
              <Button size="small" type="link" @click="openDetail(record as ContractDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as ContractDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="合同详情"
      width="880px"
    >
      <ContractDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增合同' : '修改合同'"
      width="1100px"
    >
      <ContractUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button
            :disabled="!!upsertRef?.loading || !!upsertRef?.saving"
            @click="upsertOpen = false"
          >
            取消
          </Button>
          <Button
            :disabled="!!upsertRef?.loading"
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
