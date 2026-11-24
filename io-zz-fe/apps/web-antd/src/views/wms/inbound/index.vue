<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreWarehouseDTO,
  WmsInboundAction,
  WmsInboundOrderDTO,
  WmsInboundOrderQuery,
  WmsInboundStatus,
  WmsInboundType,
} from '#/api';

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
  getWmsCoreWarehouseListApi,
  getWmsInboundPageApi,
  getWmsInboundStatusOptions,
  getWmsInboundTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import WmsInboundActionDrawer from './action.vue';
import WmsInboundDetail from './detail.vue';
import WmsInboundUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  inboundType?: WmsInboundType;
  sourceOrderNo?: string;
  status?: WmsInboundStatus;
  warehouseId?: number;
}>({
  code: undefined,
  inboundType: undefined,
  sourceOrderNo: undefined,
  status: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsInboundOrderDTO[]>([]);
const total = ref(0);

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const detailOrder = ref<null | WmsInboundOrderDTO>(null);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsInboundUpsert>>();

const actionOpen = ref(false);
const actionType = ref<WmsInboundAction>('arrive');
const actionOrder = ref<null | WmsInboundOrderDTO>(null);
const actionRef = ref<InstanceType<typeof WmsInboundActionDrawer>>();

const ACTION_TITLES: Record<WmsInboundAction, string> = {
  arrive: '到货',
  cancel: '取消入库单',
  complete: '完成入库',
  putaway: '上架',
  receive: '收货',
};

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '入库单号', width: 180 },
  {
    dataIndex: 'inboundType',
    key: 'inboundType',
    title: '入库类型',
    width: 120,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '目标仓库',
    width: 150,
  },
  {
    dataIndex: 'sourceOrderNo',
    key: 'sourceOrderNo',
    title: '来源单号',
    width: 170,
  },
  { dataIndex: 'partnerName', key: 'partnerName', title: '往来方', width: 150 },
  { dataIndex: 'planDate', key: 'planDate', title: '计划到货', width: 170 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 340 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: WmsInboundStatus) {
  if (status === 'COMPLETED') return 'success';
  if (status === 'CANCELLED') return 'error';
  if (status === 'RECEIVING') return 'processing';
  if (status === 'ARRIVED') return 'blue';
  return 'default';
}

function editable(status?: WmsInboundStatus) {
  return status === 'CREATED' || status === 'ARRIVED';
}

function canReceive(status?: WmsInboundStatus) {
  return status === 'ARRIVED' || status === 'RECEIVING';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsInboundOrderQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.sourceOrderNo)
      params.sourceOrderNo = queryForm.sourceOrderNo.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.inboundType) params.inboundType = queryForm.inboundType;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getWmsInboundPageApi(params);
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
  queryForm.sourceOrderNo = undefined;
  queryForm.warehouseId = undefined;
  queryForm.inboundType = undefined;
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

function openDetail(row: WmsInboundOrderDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOrder.value = row;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsInboundOrderDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const row = detailOrder.value;
  if (!row) return;
  detailOpen.value = false;
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openAction(action: WmsInboundAction, row: WmsInboundOrderDTO) {
  actionType.value = action;
  actionOrder.value = row;
  actionOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

async function handleActionSave() {
  await actionRef.value?.submit();
}

function handleActionSuccess() {
  actionOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getWmsInboundTypeOptions()
    .then((list) => {
      typeOptions.value = list;
    })
    .catch(() => {
      typeOptions.value = [];
    });
  getWmsInboundStatusOptions()
    .then((list) => {
      statusOptions.value = list;
    })
    .catch(() => {
      statusOptions.value = [];
    });
  getWmsCoreWarehouseListApi({ limitSize: 500 })
    .then((list: WmsCoreWarehouseDTO[]) => {
      warehouseOptions.value = list.map((item) => ({
        label: item.name || item.code || String(item.id),
        value: item.id,
      }));
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          入库单按收货 / 上架进度自动推进状态；库存数量请以 LPN 与库存流水为准。
        </span>
      </template>
      <Form.Item label="入库单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入入库单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="来源单号" name="sourceOrderNo">
        <Input
          v-model:value="queryForm.sourceOrderNo"
          allow-clear
          class="w-44"
          placeholder="请输入来源业务单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="入库类型" name="inboundType">
        <Select
          v-model:value="queryForm.inboundType"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择入库类型"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择状态"
        />
      </Form.Item>
      <Form.Item label="目标仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增入库单</Button>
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
        :scroll="{ x: 1640 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'inboundType'">
            {{ optionText(typeOptions, record.inboundType) }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'planDate'">
            {{ formatDateTime(record.planDate) }}
          </template>
          <template v-else-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-else-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsInboundOrderDTO)"
              >
                详情
              </Button>
              <Button
                v-if="editable(record.status)"
                size="small"
                type="link"
                @click="openEdit(record as WmsInboundOrderDTO)"
              >
                修改
              </Button>
              <Button
                v-if="record.status === 'CREATED'"
                size="small"
                type="link"
                @click="openAction('arrive', record as WmsInboundOrderDTO)"
              >
                到货
              </Button>
              <Button
                v-if="canReceive(record.status)"
                size="small"
                type="link"
                @click="openAction('receive', record as WmsInboundOrderDTO)"
              >
                收货
              </Button>
              <Button
                v-if="canReceive(record.status)"
                size="small"
                type="link"
                @click="openAction('putaway', record as WmsInboundOrderDTO)"
              >
                上架
              </Button>
              <Button
                v-if="record.status === 'RECEIVING'"
                size="small"
                type="link"
                @click="openAction('complete', record as WmsInboundOrderDTO)"
              >
                完成
              </Button>
              <Button
                v-if="editable(record.status)"
                size="small"
                type="link"
                @click="openAction('cancel', record as WmsInboundOrderDTO)"
              >
                取消
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="入库单详情"
      width="720px"
    >
      <WmsInboundDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button
            v-if="editable(detailOrder?.status)"
            type="primary"
            @click="goEditFromDetail"
          >
            修改
          </Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增入库单' : '修改入库单'"
      width="760px"
    >
      <WmsInboundUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">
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

    <Drawer
      v-model:open="actionOpen"
      destroy-on-close
      placement="right"
      :title="ACTION_TITLES[actionType]"
      width="560px"
    >
      <WmsInboundActionDrawer
        v-if="actionOpen && actionOrder"
        ref="actionRef"
        :action="actionType"
        :order="actionOrder"
        @success="handleActionSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!actionRef?.saving" @click="actionOpen = false">
            取消
          </Button>
          <Button
            :loading="!!actionRef?.saving"
            type="primary"
            @click="handleActionSave"
          >
            确认执行
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
