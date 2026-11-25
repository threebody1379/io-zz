<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreWarehouseDTO,
  WmsTransferDTO,
  WmsTransferQuery,
  WmsTransferStatus,
  WmsTransferType,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  message,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  cancelWmsTransferApi,
  completeWmsTransferApi,
  getWmsCoreWarehouseListApi,
  getWmsTransferPageApi,
  getWmsTransferStatusOptions,
  getWmsTransferTypeOptions,
  transitWmsTransferApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import WmsTransferDetail from './detail.vue';
import WmsTransferOperate from './operate.vue';
import WmsTransferUpsert from './upsert.vue';

type OperateAction = 'RECEIVE' | 'SHIP';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  fromWarehouseId?: number;
  sourceOrderNo?: string;
  status?: WmsTransferStatus;
  toWarehouseId?: number;
  transferType?: WmsTransferType;
}>({
  code: undefined,
  fromWarehouseId: undefined,
  sourceOrderNo: undefined,
  status: undefined,
  toWarehouseId: undefined,
  transferType: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsTransferDTO[]>([]);
const total = ref(0);

const typeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const detailRow = ref<null | WmsTransferDTO>(null);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsTransferUpsert>>();

const operateOpen = ref(false);
const operateOrder = ref<null | WmsTransferDTO>(null);
const operateAction = ref<OperateAction>();
const operateRef = ref<InstanceType<typeof WmsTransferOperate>>();
const busyRowId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '调拨单号', width: 170 },
  {
    dataIndex: 'transferType',
    key: 'transferType',
    title: '调拨类型',
    width: 120,
  },
  {
    dataIndex: 'fromWarehouseName',
    key: 'warehouses',
    title: '调出仓 → 调入仓',
    minWidth: 200,
  },
  { dataIndex: 'status', key: 'status', title: '单据状态', width: 120 },
  {
    dataIndex: 'sourceOrderNo',
    key: 'sourceOrderNo',
    title: '来源单号',
    width: 140,
  },
  { dataIndex: 'planDate', key: 'planDate', title: '计划发运', width: 170 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 300 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: WmsTransferStatus) {
  if (status === 'CREATED') return 'blue';
  if (status === 'SHIPPED') return 'processing';
  if (status === 'IN_TRANSIT') return 'orange';
  if (status === 'RECEIVED') return 'cyan';
  if (status === 'COMPLETED') return 'success';
  return 'default';
}

function editable(status?: WmsTransferStatus) {
  return status === undefined || status === 'CREATED';
}

function showShip(row: WmsTransferDTO) {
  return row.status === 'CREATED' || row.status === 'SHIPPED';
}

function showTransit(row: WmsTransferDTO) {
  return row.status === 'SHIPPED';
}

function showReceive(row: WmsTransferDTO) {
  return ['SHIPPED', 'IN_TRANSIT', 'RECEIVED'].includes(row.status ?? '');
}

function showComplete(row: WmsTransferDTO) {
  return row.status === 'RECEIVED' || row.status === 'IN_TRANSIT';
}

function showCancel(row: WmsTransferDTO) {
  return row.status === 'CREATED';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsTransferQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.transferType) params.transferType = queryForm.transferType;
    if (queryForm.status) params.status = queryForm.status;
    if (queryForm.fromWarehouseId) {
      params.fromWarehouseId = queryForm.fromWarehouseId;
    }
    if (queryForm.toWarehouseId) params.toWarehouseId = queryForm.toWarehouseId;
    if (queryForm.sourceOrderNo) {
      params.sourceOrderNo = queryForm.sourceOrderNo.trim();
    }
    const pageData = await getWmsTransferPageApi(params);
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
  queryForm.transferType = undefined;
  queryForm.status = undefined;
  queryForm.fromWarehouseId = undefined;
  queryForm.toWarehouseId = undefined;
  queryForm.sourceOrderNo = undefined;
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

function openDetail(row: WmsTransferDTO) {
  detailId.value = row.id;
  detailRow.value = row;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsTransferDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openOperate(row: WmsTransferDTO, action: OperateAction) {
  operateOrder.value = row;
  operateAction.value = action;
  operateOpen.value = true;
}

function handleOperateSuccess() {
  operateOpen.value = false;
  operateOrder.value = null;
  operateAction.value = undefined;
  loadData();
}

function operateTitle() {
  const labels: Record<OperateAction, string> = {
    SHIP: '调拨发运',
    RECEIVE: '调入确认',
  };
  const action = operateAction.value ? labels[operateAction.value] : '调拨作业';
  return `${action}${operateOrder.value?.code ? ` · ${operateOrder.value.code}` : ''}`;
}

async function runSimpleAction(
  row: WmsTransferDTO,
  action: 'CANCEL' | 'COMPLETE' | 'TRANSIT',
) {
  const { id, version } = row;
  if (id === undefined || version === undefined) {
    message.error('缺少调拨单版本号，请刷新后重试');
    return;
  }
  if (busyRowId.value === id) return;
  busyRowId.value = id;
  try {
    const params = { orderId: id, version };
    if (action === 'TRANSIT') await transitWmsTransferApi(params);
    if (action === 'COMPLETE') await completeWmsTransferApi(params);
    if (action === 'CANCEL') await cancelWmsTransferApi(params);
    const done: Record<typeof action, string> = {
      CANCEL: '调拨单已取消',
      COMPLETE: '调拨已完成',
      TRANSIT: '已确认在途',
    };
    message.success(done[action]);
    loadData();
  } finally {
    busyRowId.value = undefined;
  }
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

async function handleOperateSave() {
  await operateRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getWmsTransferTypeOptions()
    .then((list) => {
      typeOptions.value = list;
    })
    .catch(() => {
      typeOptions.value = [];
    });
  getWmsTransferStatusOptions()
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
          调拨单驱动两端库存流水；发运 / 调入确认在抽屉中按 LPN 逐行处理。
        </span>
      </template>
      <Form.Item label="调拨单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入调拨单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="调拨类型" name="transferType">
        <Select
          v-model:value="queryForm.transferType"
          :options="
            typeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择调拨类型"
        />
      </Form.Item>
      <Form.Item label="单据状态" name="status">
        <Select
          v-model:value="queryForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择单据状态"
        />
      </Form.Item>
      <Form.Item label="调出仓" name="fromWarehouseId">
        <Select
          v-model:value="queryForm.fromWarehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择调出仓"
          show-search
        />
      </Form.Item>
      <Form.Item label="调入仓" name="toWarehouseId">
        <Select
          v-model:value="queryForm.toWarehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择调入仓"
          show-search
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增调拨单</Button>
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
        :scroll="{ x: 1420 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'transferType'">
            {{ optionText(typeOptions, record.transferType) }}
          </template>
          <template v-else-if="column.key === 'warehouses'">
            {{ record.fromWarehouseName || '-' }} →
            {{ record.toWarehouseName || '-' }}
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
            <Space size="small" wrap>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsTransferDTO)"
              >
                详情
              </Button>
              <Button
                v-if="editable(record.status)"
                size="small"
                type="link"
                @click="openEdit(record as WmsTransferDTO)"
              >
                修改
              </Button>
              <Button
                v-if="showShip(record as WmsTransferDTO)"
                size="small"
                type="link"
                @click="openOperate(record as WmsTransferDTO, 'SHIP')"
              >
                发运
              </Button>
              <Button
                v-if="showTransit(record as WmsTransferDTO)"
                :disabled="busyRowId === record.id"
                size="small"
                type="link"
                @click="runSimpleAction(record as WmsTransferDTO, 'TRANSIT')"
              >
                确认在途
              </Button>
              <Button
                v-if="showReceive(record as WmsTransferDTO)"
                size="small"
                type="link"
                @click="openOperate(record as WmsTransferDTO, 'RECEIVE')"
              >
                收货
              </Button>
              <Button
                v-if="showComplete(record as WmsTransferDTO)"
                :disabled="busyRowId === record.id"
                size="small"
                type="link"
                @click="runSimpleAction(record as WmsTransferDTO, 'COMPLETE')"
              >
                完成
              </Button>
              <Popconfirm
                v-if="showCancel(record as WmsTransferDTO)"
                title="取消后不可恢复，确认取消该调拨单？"
                @confirm="runSimpleAction(record as WmsTransferDTO, 'CANCEL')"
              >
                <Button
                  :disabled="busyRowId === record.id"
                  danger
                  size="small"
                  type="link"
                >
                  取消
                </Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="调拨单详情"
      width="820px"
    >
      <WmsTransferDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button @click="detailOpen = false">关闭</Button>
          <Button
            v-if="editable(detailRow?.status)"
            type="primary"
            @click="
              () => {
                const row = detailRow;
                if (!row) return;
                detailOpen = false;
                openEdit(row);
              }
            "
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
      :title="upsertId === undefined ? '新增调拨单' : '修改调拨单'"
      width="min(960px, 94vw)"
    >
      <WmsTransferUpsert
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
      v-model:open="operateOpen"
      destroy-on-close
      placement="right"
      :title="operateTitle()"
      width="min(1080px, 94vw)"
    >
      <WmsTransferOperate
        v-if="operateOpen && operateOrder && operateAction"
        ref="operateRef"
        :action="operateAction"
        :order="operateOrder"
        @success="handleOperateSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!operateRef?.saving" @click="operateOpen = false">
            取消
          </Button>
          <Button
            :loading="!!operateRef?.saving"
            type="primary"
            @click="handleOperateSave"
          >
            {{ operateRef?.submitLabel || '提交' }}
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
