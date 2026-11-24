<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  WmsCoreLocationDTO,
  WmsCoreLocationQuery,
  WmsCoreLocationType,
  WmsCoreWarehouseDTO,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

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

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreLocationPageApi,
  getWmsCoreLocationTypeOptions,
  getWmsCoreWarehouseListApi,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsLocationDetail from './detail.vue';
import WmsLocationUpsert from './upsert.vue';

const props = defineProps<{
  /** 嵌入仓库管理抽屉：隐藏页面外壳并固定仓库 */
  embedded?: boolean;
  /** 当前仓库 ID（嵌入模式必传） */
  warehouseId?: number;
  /** 当前仓库名称（仅用于提示） */
  warehouseName?: string;
  /** 当前库区 ID（由库区行「库位」入口带入，按库区过滤） */
  zoneId?: number;
  /** 当前库区名称（仅用于提示） */
  zoneName?: string;
}>();

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  type?: WmsCoreLocationType;
  warehouseId?: number;
  zoneId?: number;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
  type: undefined,
  warehouseId: undefined,
  zoneId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreLocationDTO[]>([]);
const total = ref(0);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
const typeOptions = ref<{ code: string; name: string }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsLocationUpsert>>();

/** 列表列定义（嵌入模式下仓库列改展示所属库区） */
const columns = computed<TableColumnsType>(() => {
  const all: TableColumnsType = [
    { dataIndex: 'code', key: 'code', title: '库位编码', width: 140 },
    { dataIndex: 'name', key: 'name', title: '库位名称', width: 150 },
    {
      dataIndex: 'warehouseName',
      key: 'warehouseName',
      title: '仓库 / 库区',
      minWidth: 170,
    },
    { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
    { dataIndex: 'aisle', key: 'aisle', title: '巷道 / 货架 / 层', width: 150 },
    { dataIndex: 'capacityQty', key: 'capacityQty', title: '容量', width: 90 },
    { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
    { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
    { key: 'operation', title: '操作', fixed: 'right', width: 140 },
  ];
  if (!props.embedded) return all;
  return all.map((item) =>
    item.key === 'warehouseName' ? { ...item, title: '所属库区', width: 150 } : item,
  );
});

function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function typeText(type?: WmsCoreLocationType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
}

/** 嵌入模式下的范围提示（仓库 / 库区） */
const embeddedScopeText = computed(() => {
  if (!props.embedded) return '';
  const warehouse = props.warehouseName || props.warehouseId;
  const zone = props.zoneId ? ` / 库区：${props.zoneName || props.zoneId}` : '';
  return `当前仓库：${warehouse}${zone}；`;
});

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreLocationQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.nameLike) params.nameLike = queryForm.nameLike.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.zoneId) params.zoneId = queryForm.zoneId;
    if (queryForm.type) params.type = queryForm.type;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getWmsCoreLocationPageApi(params);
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
  if (!props.embedded) queryForm.warehouseId = undefined;
  queryForm.zoneId = props.embedded ? props.zoneId : undefined;
  queryForm.type = undefined;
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

function openDetail(row: WmsCoreLocationDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsCoreLocationDTO) {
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

watch(
  () => props.warehouseId,
  (id) => {
    if (!props.embedded) return;
    queryForm.warehouseId = id;
    handleSearch();
  },
);

watch(
  () => props.zoneId,
  (id) => {
    if (!props.embedded) return;
    queryForm.zoneId = id;
    handleSearch();
  },
);

onMounted(() => {
  if (props.embedded) {
    queryForm.warehouseId = props.warehouseId;
    queryForm.zoneId = props.zoneId;
  }
  loadData();
  if (!props.embedded) {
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
  }
  getWmsCoreLocationTypeOptions()
    .then((list) => {
      typeOptions.value = list;
    })
    .catch(() => {
      typeOptions.value = [];
    });
});
</script>

<template>
  <component :is="embedded ? 'div' : Page">
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-text-tertiary">
          {{ embeddedScopeText }}
          收货暂存位（STAGING）每个仓库仅允许一个；库区须与库位同仓，停用库区的库位不能作为作业目标。
        </span>
      </template>
      <Form.Item label="库位编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-36"
          placeholder="请输入库位编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="库位名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-40"
          placeholder="模糊匹配库位名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item v-if="!embedded" label="仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="库位类型" name="type">
        <Select
          v-model:value="queryForm.type"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
          allow-clear
          class="w-32"
          placeholder="请选择类型"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
          allow-clear
          class="w-28"
          placeholder="请选择状态"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增库位</Button>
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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'warehouseName'">
            <template v-if="embedded">
              <div class="text-sm">
                {{ record.zoneName || record.zoneCode || '-' }}
              </div>
            </template>
            <template v-else>
              <div class="text-sm">{{ record.warehouseName || '-' }}</div>
              <div class="text-xs text-muted-foreground">
                {{ record.zoneName || record.zoneCode || '' }}
              </div>
            </template>
          </template>
          <template v-if="column.key === 'type'">{{
            typeText(record.type)
          }}</template>
          <template v-if="column.key === 'aisle'">
            {{
              [record.aisle, record.rack, record.level]
                .filter(Boolean)
                .join(' / ') || '-'
            }}
          </template>
          <template v-if="column.key === 'capacityQty'">{{
            fmt(record.capacityQty)
          }}</template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">{{
            formatDateTime(record.createTime)
          }}</template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button
                size="small"
                type="link"
                @click="openDetail(record as WmsCoreLocationDTO)"
                >详情</Button
              >
              <Button
                size="small"
                type="link"
                @click="openEdit(record as WmsCoreLocationDTO)"
                >修改</Button
              >
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="库位详情"
      width="580px"
    >
      <WmsLocationDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增库位' : '修改库位'"
      width="560px"
    >
      <WmsLocationUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :warehouse-id="embedded ? warehouseId : undefined"
        :zone-id="embedded ? zoneId : undefined"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false"
            >取消</Button
          >
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
            >保存</Button
          >
        </Space>
      </template>
    </Drawer>
  </component>
</template>
