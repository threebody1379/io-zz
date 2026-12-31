<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  WmsCoreLpnDTO,
  WmsCoreLpnQuery,
  WmsCoreLpnType,
  WmsCoreStockAction,
  WmsCoreWarehouseDTO,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Dropdown,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreLpnPageApi,
  getWmsCoreLpnTypeOptions,
  getWmsCoreWarehouseListApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsLpnDetail from './detail.vue';
import WmsStockOperation from './stock-operation.vue';

/** 查询表单 */
const queryForm = reactive<{
  batchNo?: string;
  codeLike?: string;
  lpnType?: WmsCoreLpnType;
  skuCode?: string;
  warehouseId?: number;
}>({
  batchNo: undefined,
  codeLike: undefined,
  lpnType: undefined,
  skuCode: undefined,
  warehouseId: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreLpnDTO[]>([]);
const total = ref(0);

const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const lpnTypeOptions = ref<{ code: string; name: string }[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 库存作业抽屉 */
const operationOpen = ref(false);
const operationAction = ref<WmsCoreStockAction>('receive');
const operationLpn = ref<null | WmsCoreLpnDTO>(null);
const operationRef = ref<InstanceType<typeof WmsStockOperation>>();

/** LPN 行可执行的作业 */
const ACTIONS: { key: WmsCoreStockAction; label: string }[] = [
  { key: 'putaway', label: '上架' },
  { key: 'move', label: '移库' },
  { key: 'reserve', label: '订单占用' },
  { key: 'release', label: '订单释放' },
  { key: 'ship', label: '销售出库' },
  { key: 'adjust', label: '盘点调整' },
  { key: 'freeze', label: '库存冻结' },
];

/** 每行菜单点击时直接带上当前 LPN，避免依赖Dropdown触发元素的事件冒泡 */
function actionMenu(lpn: WmsCoreLpnDTO) {
  return {
    items: ACTIONS.map((item) => ({ key: item.key, label: item.label })),
    onClick: ({ key }: { key: string | number }) => {
      openOperation(key as WmsCoreStockAction, lpn);
    },
  };
}

const operationTitle = computed(
  () =>
    ACTIONS.find((item) => item.key === operationAction.value)?.label ??
    '库存作业',
);

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: 'LPN 编码', width: 180 },
  { dataIndex: 'lpnType', key: 'lpnType', title: '容器', width: 90 },
  { dataIndex: 'skuName', key: 'skuName', title: '商品SKU', minWidth: 180 },
  {
    dataIndex: 'warehouseName',
    key: 'warehouseName',
    title: '仓库 / 库位',
    width: 180,
  },
  { dataIndex: 'batchNo', key: 'batchNo', title: '批次号', width: 130 },
  { dataIndex: 'availableQty', key: 'availableQty', title: '可用', width: 90 },
  { dataIndex: 'lockedQty', key: 'lockedQty', title: '锁定', width: 90 },
  { dataIndex: 'frozenQty', key: 'frozenQty', title: '冻结', width: 90 },
  { dataIndex: 'totalQty', key: 'totalQty', title: '总量', width: 90 },
  { dataIndex: 'expiryDate', key: 'expiryDate', title: '有效期至', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 150 },
];

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

/** 容器类型 → 文本 */
function lpnTypeText(type?: WmsCoreLpnType) {
  return (
    lpnTypeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreLpnQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.codeLike) params.codeLike = queryForm.codeLike.trim();
    if (queryForm.skuCode) params.skuCode = queryForm.skuCode.trim();
    if (queryForm.batchNo) params.batchNo = queryForm.batchNo.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.lpnType) params.lpnType = queryForm.lpnType;
    const pageData = await getWmsCoreLpnPageApi(params);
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
  queryForm.codeLike = undefined;
  queryForm.skuCode = undefined;
  queryForm.batchNo = undefined;
  queryForm.warehouseId = undefined;
  queryForm.lpnType = undefined;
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

function openDetail(row: WmsCoreLpnDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

/** 打开库存作业抽屉 */
function openOperation(
  action: WmsCoreStockAction,
  lpn: null | WmsCoreLpnDTO = null,
) {
  operationAction.value = action;
  operationLpn.value = lpn;
  operationOpen.value = true;
}

async function handleOperationSave() {
  await operationRef.value?.submit();
}

function handleOperationSuccess() {
  operationOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getWmsCoreWarehouseListApi({ limitSize: 200 })
    .then((list) => {
      warehouseOptions.value = (list ?? []).map(
        (item: WmsCoreWarehouseDTO) => ({
          label: item.name || item.code || String(item.id),
          value: item.id,
        }),
      );
    })
    .catch(() => {
      warehouseOptions.value = [];
    });
  getWmsCoreLpnTypeOptions()
    .then((list) => {
      lpnTypeOptions.value = list;
    })
    .catch(() => {
      lpnTypeOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          库存以 LPN 为唯一真源，数量只能通过「库存作业」变更；四态数量满足 可用
          + 锁定 + 冻结 = 总量。
        </span>
      </template>
      <Form.Item label="LPN 编码" name="codeLike">
        <Input
          v-model:value="queryForm.codeLike"
          allow-clear
          class="w-48"
          placeholder="模糊匹配 LPN 编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="SKU编码" name="skuCode">
        <Input
          v-model:value="queryForm.skuCode"
          allow-clear
          class="w-40"
          placeholder="精确匹配 SKU编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="批次号" name="batchNo">
        <Input
          v-model:value="queryForm.batchNo"
          allow-clear
          class="w-40"
          placeholder="请输入批次号"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="容器类型" name="lpnType">
        <Select
          v-model:value="queryForm.lpnType"
          :options="
            lpnTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择类型"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openOperation('receive')"
          >无单据收货 / 补录收货</Button
        >
      </template>
      <template #extra>
        <span class="text-xs text-text-tertiary">共 {{ total }} 个 LPN</span>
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
        :scroll="{ x: 1580 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'lpnType'">
            <Tag>{{ lpnTypeText(record.lpnType) }}</Tag>
          </template>
          <template v-if="column.key === 'skuName'">
            <div class="break-all text-sm">{{ record.skuName || '-' }}</div>
            <div class="text-xs text-muted-foreground">
              {{ record.skuCode || '' }}
            </div>
          </template>
          <template v-if="column.key === 'warehouseName'">
            <div class="text-sm">{{ record.warehouseName || '-' }}</div>
            <div class="text-xs text-muted-foreground">
              {{ record.locationCode || '在途/未上架' }}
            </div>
          </template>
          <template v-if="column.key === 'availableQty'">{{
            fmt(record.availableQty)
          }}</template>
          <template v-if="column.key === 'lockedQty'">{{
            fmt(record.lockedQty)
          }}</template>
          <template v-if="column.key === 'frozenQty'">{{
            fmt(record.frozenQty)
          }}</template>
          <template v-if="column.key === 'totalQty'">{{
            fmt(record.totalQty)
          }}</template>
          <template v-if="column.key === 'createTime'">{{
            formatDateTime(record.createTime)
          }}</template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsCoreLpnDTO)"
                >详情</Button
              >
              <Dropdown :menu="actionMenu(record as WmsCoreLpnDTO)">
                <Button size="small" type="link">库存作业</Button>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="LPN 详情"
      width="620px"
    >
      <WmsLpnDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="operationOpen"
      destroy-on-close
      placement="right"
      :title="
        operationAction === 'receive'
          ? '无单据收货 / 补录收货'
          : `${operationTitle} - ${operationLpn?.code || ''}`
      "
      width="560px"
    >
      <WmsStockOperation
        v-if="operationOpen"
        ref="operationRef"
        :action="operationAction"
        :lpn="operationLpn"
        @success="handleOperationSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button
            :disabled="!!operationRef?.saving"
            @click="operationOpen = false"
            >取消</Button
          >
          <Button
            :loading="!!operationRef?.saving"
            type="primary"
            @click="handleOperationSave"
            >提交</Button
          >
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
