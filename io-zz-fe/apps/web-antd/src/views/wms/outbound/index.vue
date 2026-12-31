<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreWarehouseDTO,
  WmsOutboundAction,
  WmsOutboundOrderDTO,
  WmsOutboundOrderQuery,
  WmsOutboundStatus,
  WmsOutboundType,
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
  getWmsOutboundPageApi,
  getWmsOutboundStatusOptions,
  getWmsOutboundTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import WmsOutboundActionDrawer from './action.vue';
import WmsOutboundDetail from './detail.vue';
import WmsOutboundUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  outboundType?: WmsOutboundType;
  sourceOrderNo?: string;
  status?: WmsOutboundStatus;
  warehouseId?: number;
}>({
  code: undefined,
  outboundType: undefined,
  sourceOrderNo: undefined,
  status: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsOutboundOrderDTO[]>([]);
const total = ref(0);

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const detailOrder = ref<null | WmsOutboundOrderDTO>(null);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsOutboundUpsert>>();

const actionOpen = ref(false);
const actionType = ref<WmsOutboundAction>('allocate');
const actionOrder = ref<null | WmsOutboundOrderDTO>(null);
const actionRef = ref<InstanceType<typeof WmsOutboundActionDrawer>>();

const ACTION_TITLES: Record<WmsOutboundAction, string> = {
  allocate: '分配库存',
  cancel: '取消出库单',
  check: '复核',
  complete: '完成出库',
  pick: '拣货',
  ship: '发货',
};

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '出库单号', width: 180 },
  {
    dataIndex: 'outboundType',
    key: 'outboundType',
    title: '出库类型',
    width: 120,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '出库仓库',
    width: 150,
  },
  {
    dataIndex: 'sourceOrderNo',
    key: 'sourceOrderNo',
    title: '来源单号',
    width: 170,
  },
  {
    dataIndex: 'receiverName',
    key: 'receiverName',
    title: '收货方',
    width: 150,
  },
  { dataIndex: 'consignee', key: 'consignee', title: '收货人', width: 110 },
  { dataIndex: 'planDate', key: 'planDate', title: '计划发货', width: 170 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 390 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: WmsOutboundStatus) {
  if (status === 'COMPLETED') return 'success';
  if (status === 'CANCELLED') return 'error';
  if (status === 'SHIPPED') return 'purple';
  if (status === 'CHECKED') return 'cyan';
  if (status === 'PICKING') return 'processing';
  if (status === 'ALLOCATED') return 'blue';
  return 'default';
}

function editable(status?: WmsOutboundStatus) {
  return status === 'CREATED';
}

function canPick(status?: WmsOutboundStatus) {
  return status === 'ALLOCATED' || status === 'PICKING';
}

function canCancel(status?: WmsOutboundStatus) {
  return status === 'CREATED' || status === 'ALLOCATED';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsOutboundOrderQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.sourceOrderNo)
      params.sourceOrderNo = queryForm.sourceOrderNo.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.outboundType) params.outboundType = queryForm.outboundType;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getWmsOutboundPageApi(params);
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
  queryForm.outboundType = undefined;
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

function openDetail(row: WmsOutboundOrderDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOrder.value = row;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsOutboundOrderDTO) {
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

function openAction(action: WmsOutboundAction, row: WmsOutboundOrderDTO) {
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
  getWmsOutboundTypeOptions()
    .then((list) => {
      typeOptions.value = list;
    })
    .catch(() => {
      typeOptions.value = [];
    });
  getWmsOutboundStatusOptions()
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
          出库单按分配 / 拣货 / 复核进度推进状态；库存数量请以 LPN
          与库存流水为准。
        </span>
      </template>
      <Form.Item label="出库单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入出库单号"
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
      <Form.Item label="出库类型" name="outboundType">
        <Select
          v-model:value="queryForm.outboundType"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择出库类型"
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
      <Form.Item label="出库仓库" name="warehouseId">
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
        <Button type="primary" @click="openCreate">新增出库单</Button>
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
        :scroll="{ x: 1740 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'outboundType'">
            {{ optionText(typeOptions, record.outboundType) }}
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
                @click="openDetail(record as WmsOutboundOrderDTO)"
              >
                详情
              </Button>
              <Button
                v-if="editable(record.status)"
                size="small"
                type="link"
                @click="openEdit(record as WmsOutboundOrderDTO)"
              >
                修改
              </Button>
              <Button
                v-if="record.status === 'CREATED'"
                size="small"
                type="link"
                @click="openAction('allocate', record as WmsOutboundOrderDTO)"
              >
                分配
              </Button>
              <Button
                v-if="canPick(record.status)"
                size="small"
                type="link"
                @click="openAction('pick', record as WmsOutboundOrderDTO)"
              >
                拣货
              </Button>
              <Button
                v-if="record.status === 'PICKING'"
                size="small"
                type="link"
                @click="openAction('check', record as WmsOutboundOrderDTO)"
              >
                复核
              </Button>
              <Button
                v-if="record.status === 'CHECKED'"
                size="small"
                type="link"
                @click="openAction('ship', record as WmsOutboundOrderDTO)"
              >
                发货
              </Button>
              <Button
                v-if="record.status === 'SHIPPED'"
                size="small"
                type="link"
                @click="openAction('complete', record as WmsOutboundOrderDTO)"
              >
                完成
              </Button>
              <Button
                v-if="canCancel(record.status)"
                size="small"
                type="link"
                @click="openAction('cancel', record as WmsOutboundOrderDTO)"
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
      title="出库单详情"
      width="780px"
    >
      <WmsOutboundDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增出库单' : '修改出库单'"
      width="min(1080px, 92vw)"
    >
      <WmsOutboundUpsert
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
      <WmsOutboundActionDrawer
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
