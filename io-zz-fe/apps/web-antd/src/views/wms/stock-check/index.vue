<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreWarehouseDTO,
  WmsStockCheckDTO,
  WmsStockCheckQuery,
  WmsStockCheckScopeType,
  WmsStockCheckStatus,
  WmsStockCheckType,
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
  cancelWmsStockCheckApi,
  completeWmsStockCheckApi,
  generateWmsStockCheckApi,
  getWmsCoreLocationListApi,
  getWmsCoreWarehouseListApi,
  getWmsCoreZoneListApi,
  getWmsStockCheckPageApi,
  getWmsStockCheckScopeTypeOptions,
  getWmsStockCheckStatusOptions,
  getWmsStockCheckTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import WmsStockCheckDetail from './detail.vue';
import WmsStockCheckOperate from './operate.vue';
import WmsStockCheckUpsert from './upsert.vue';

type OperateAction = 'CONFIRM' | 'COUNT' | 'RECOUNT';

/** 查询表单 */
const queryForm = reactive<{
  checkType?: WmsStockCheckType;
  code?: string;
  recheckFlag?: 'false' | 'true';
  scopeType?: WmsStockCheckScopeType;
  status?: WmsStockCheckStatus;
  warehouseId?: number;
}>({
  checkType: undefined,
  code: undefined,
  recheckFlag: undefined,
  scopeType: undefined,
  status: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsStockCheckDTO[]>([]);
const total = ref(0);

const checkTypeOptions = ref<{ code: string; name: string }[]>([]);
const scopeTypeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const zoneNames = ref(new Map<number, string>());
const locationNames = ref(new Map<number, string>());

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);
const detailRow = ref<null | WmsStockCheckDTO>(null);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsStockCheckUpsert>>();

const operateOpen = ref(false);
const operateCheck = ref<null | WmsStockCheckDTO>(null);
const operateAction = ref<OperateAction>();
const operateRef = ref<InstanceType<typeof WmsStockCheckOperate>>();
const busyRowId = ref<number>();

const recheckOptions = [
  { label: '是', value: 'true' },
  { label: '否', value: 'false' },
];

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '盘点单号', width: 170 },
  { dataIndex: 'checkType', key: 'checkType', title: '盘点类型', width: 110 },
  {
    dataIndex: 'scopeType',
    key: 'scopeType',
    title: '盘点范围',
    minWidth: 180,
  },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '盘点仓库',
    width: 140,
  },
  { dataIndex: 'status', key: 'status', title: '单据状态', width: 130 },
  { dataIndex: 'recheckFlag', key: 'recheckFlag', title: '复盘', width: 80 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 340 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function scopeText(record: WmsStockCheckDTO) {
  const type = optionText(scopeTypeOptions.value, record.scopeType);
  if (!record.scopeId) return type;
  const name =
    record.scopeType === 'ZONE'
      ? zoneNames.value.get(record.scopeId)
      : locationNames.value.get(record.scopeId);
  return `${type} · ${name || `#${record.scopeId}`}`;
}

function statusColor(status?: WmsStockCheckStatus) {
  if (status === 'CREATED') return 'blue';
  if (status === 'COUNTING') return 'processing';
  if (status === 'RECOUNTING') return 'orange';
  if (status === 'CONFIRMED') return 'cyan';
  if (status === 'COMPLETED') return 'success';
  return 'default';
}

function editable(status?: WmsStockCheckStatus) {
  return status === undefined || status === 'CREATED';
}

function showGenerate(row: WmsStockCheckDTO) {
  return row.status === 'CREATED' && row.checkType === 'DYNAMIC';
}

function showCount(row: WmsStockCheckDTO) {
  return row.status === 'COUNTING';
}

function showRecount(row: WmsStockCheckDTO) {
  return row.status === 'RECOUNTING';
}

function showConfirm(row: WmsStockCheckDTO) {
  return row.status === 'RECOUNTING';
}

function showComplete(row: WmsStockCheckDTO) {
  return row.status === 'CONFIRMED';
}

function showCancel(row: WmsStockCheckDTO) {
  return ['COUNTING', 'CREATED', 'RECOUNTING'].includes(row.status ?? '');
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsStockCheckQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.checkType) params.checkType = queryForm.checkType;
    if (queryForm.scopeType) params.scopeType = queryForm.scopeType;
    if (queryForm.status) params.status = queryForm.status;
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.recheckFlag !== undefined) {
      params.recheckFlag = queryForm.recheckFlag === 'true';
    }
    const pageData = await getWmsStockCheckPageApi(params);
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
  queryForm.checkType = undefined;
  queryForm.scopeType = undefined;
  queryForm.status = undefined;
  queryForm.warehouseId = undefined;
  queryForm.recheckFlag = undefined;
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

function openDetail(row: WmsStockCheckDTO) {
  detailId.value = row.id;
  detailRow.value = row;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsStockCheckDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openOperate(row: WmsStockCheckDTO, action: OperateAction) {
  operateCheck.value = row;
  operateAction.value = action;
  operateOpen.value = true;
}

function handleOperateSuccess() {
  operateOpen.value = false;
  operateCheck.value = null;
  operateAction.value = undefined;
  loadData();
}

function operateTitle() {
  const labels: Record<OperateAction, string> = {
    COUNT: '录入实盘',
    RECOUNT: '复盘',
    CONFIRM: '差异确认',
  };
  const action = operateAction.value ? labels[operateAction.value] : '盘点作业';
  return `${action}${operateCheck.value?.code ? ` · ${operateCheck.value.code}` : ''}`;
}

async function handleGenerate(row: WmsStockCheckDTO) {
  const { id, version } = row;
  if (id === undefined || version === undefined) {
    message.error('缺少盘点单版本号，请刷新后重试');
    return;
  }
  if (busyRowId.value === id) return;
  busyRowId.value = id;
  try {
    await generateWmsStockCheckApi({ checkId: id, version });
    message.success('盘点明细已生成，请录入实盘');
    loadData();
  } finally {
    busyRowId.value = undefined;
  }
}

async function handleComplete(row: WmsStockCheckDTO) {
  const { id, version } = row;
  if (id === undefined || version === undefined) {
    message.error('缺少盘点单版本号，请刷新后重试');
    return;
  }
  if (busyRowId.value === id) return;
  busyRowId.value = id;
  try {
    await completeWmsStockCheckApi({ checkId: id, version });
    message.success('盘点已完成');
    loadData();
  } finally {
    busyRowId.value = undefined;
  }
}

async function handleCancel(row: WmsStockCheckDTO) {
  const { id, version } = row;
  if (id === undefined || version === undefined) {
    message.error('缺少盘点单版本号，请刷新后重试');
    return;
  }
  if (busyRowId.value === id) return;
  busyRowId.value = id;
  try {
    await cancelWmsStockCheckApi({ checkId: id, version });
    message.success('盘点单已取消');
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
  getWmsStockCheckTypeOptions()
    .then((list) => {
      checkTypeOptions.value = list;
    })
    .catch(() => {
      checkTypeOptions.value = [];
    });
  getWmsStockCheckScopeTypeOptions()
    .then((list) => {
      scopeTypeOptions.value = list;
    })
    .catch(() => {
      scopeTypeOptions.value = [];
    });
  getWmsStockCheckStatusOptions()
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
  getWmsCoreZoneListApi({ limitSize: 500 })
    .then((list) => {
      zoneNames.value = new Map(
        list.map((item) => [item.id, item.name || item.code || `#${item.id}`]),
      );
    })
    .catch(() => {
      zoneNames.value = new Map();
    });
  getWmsCoreLocationListApi({ limitSize: 500 })
    .then((list) => {
      locationNames.value = new Map(
        list.map((item) => [item.id, item.code || item.name || `#${item.id}`]),
      );
    })
    .catch(() => {
      locationNames.value = new Map();
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          账面数量按 LPN 实时查询；生成 / 完成 / 取消直接执行，录入 / 复盘 /
          差异确认在抽屉中处理。
        </span>
      </template>
      <Form.Item label="盘点单号" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入盘点单号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="盘点类型" name="checkType">
        <Select
          v-model:value="queryForm.checkType"
          :options="
            checkTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择盘点类型"
        />
      </Form.Item>
      <Form.Item label="盘点范围" name="scopeType">
        <Select
          v-model:value="queryForm.scopeType"
          :options="
            scopeTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-36"
          placeholder="请选择盘点范围"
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
      <Form.Item label="盘点仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="是否复盘" name="recheckFlag">
        <Select
          v-model:value="queryForm.recheckFlag"
          :options="recheckOptions"
          allow-clear
          class="w-24"
          placeholder="全部"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增盘点单</Button>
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
        :scroll="{ x: 1240 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'checkType'">
            {{ optionText(checkTypeOptions, record.checkType) }}
          </template>
          <template v-else-if="column.key === 'scopeType'">
            {{ scopeText(record as WmsStockCheckDTO) }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="statusColor(record.status)">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'recheckFlag'">
            {{ record.recheckFlag ? '是' : '否' }}
          </template>
          <template v-else-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-else-if="column.key === 'operation'">
            <Space size="small" wrap>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsStockCheckDTO)"
              >
                详情
              </Button>
              <Button
                v-if="editable(record.status)"
                size="small"
                type="link"
                @click="openEdit(record as WmsStockCheckDTO)"
              >
                修改
              </Button>
              <Button
                v-if="showGenerate(record as WmsStockCheckDTO)"
                :disabled="busyRowId === record.id"
                size="small"
                type="link"
                @click="handleGenerate(record as WmsStockCheckDTO)"
              >
                生成明细
              </Button>
              <Button
                v-if="showCount(record as WmsStockCheckDTO)"
                size="small"
                type="link"
                @click="openOperate(record as WmsStockCheckDTO, 'COUNT')"
              >
                录实盘
              </Button>
              <Button
                v-if="showRecount(record as WmsStockCheckDTO)"
                size="small"
                type="link"
                @click="openOperate(record as WmsStockCheckDTO, 'RECOUNT')"
              >
                复盘
              </Button>
              <Button
                v-if="showConfirm(record as WmsStockCheckDTO)"
                size="small"
                type="link"
                @click="openOperate(record as WmsStockCheckDTO, 'CONFIRM')"
              >
                确认差异
              </Button>
              <Button
                v-if="showComplete(record as WmsStockCheckDTO)"
                :disabled="busyRowId === record.id"
                size="small"
                type="link"
                @click="handleComplete(record as WmsStockCheckDTO)"
              >
                完成
              </Button>
              <Popconfirm
                v-if="showCancel(record as WmsStockCheckDTO)"
                title="取消后不可恢复，确认取消该盘点单？"
                @confirm="handleCancel(record as WmsStockCheckDTO)"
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
      title="盘点单详情"
      width="780px"
    >
      <WmsStockCheckDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增盘点单' : '修改盘点单'"
      width="min(900px, 92vw)"
    >
      <WmsStockCheckUpsert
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
      <WmsStockCheckOperate
        v-if="operateOpen && operateCheck && operateAction"
        ref="operateRef"
        :action="operateAction"
        :check="operateCheck"
        @success="handleOperateSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!operateRef?.saving" @click="operateOpen = false">
            取消
          </Button>
          <Button
            :disabled="operateAction === 'CONFIRM' && !!operateRef?.needRecount"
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
