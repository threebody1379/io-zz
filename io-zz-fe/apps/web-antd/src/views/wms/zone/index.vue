<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  WmsCoreWarehouseDTO,
  WmsCoreZoneDTO,
  WmsCoreZoneQuery,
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

import { getWmsCoreWarehouseListApi, getWmsCoreZonePageApi } from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsZoneDetail from './detail.vue';
import WmsZoneUpsert from './upsert.vue';

const props = defineProps<{
  /** 嵌入仓库管理抽屉：隐藏页面外壳并固定仓库 */
  embedded?: boolean;
  /** 当前仓库 ID（嵌入模式必传） */
  warehouseId?: number;
  /** 当前仓库名称（仅用于提示） */
  warehouseName?: string;
}>();

const emit = defineEmits<{
  /** 从库区行进入库位维护（按该库区过滤） */
  viewLocations: [zone: WmsCoreZoneDTO];
}>();

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  warehouseId?: number;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
  warehouseId: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreZoneDTO[]>([]);
const total = ref(0);
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsZoneUpsert>>();

/** 列表列定义（嵌入模式隐藏所属仓库列） */
const columns = computed<TableColumnsType>(() => {
  const all: TableColumnsType = [
    { dataIndex: 'code', key: 'code', title: '库区编码', width: 150 },
    { dataIndex: 'name', key: 'name', title: '库区名称', minWidth: 170 },
    {
      dataIndex: 'warehouseName',
      key: 'warehouseName',
      title: '所属仓库',
      width: 150,
    },
    { dataIndex: 'remark', key: 'remark', title: '备注', width: 200 },
    { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
    { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
    { key: 'operation', title: '操作', fixed: 'right', width: 200 },
  ];
  return props.embedded
    ? all.filter((item) => item.key !== 'warehouseName')
    : all;
});

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreZoneQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.nameLike) params.nameLike = queryForm.nameLike.trim();
    if (queryForm.warehouseId) params.warehouseId = queryForm.warehouseId;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getWmsCoreZonePageApi(params);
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

function openDetail(row: WmsCoreZoneDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsCoreZoneDTO) {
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

onMounted(() => {
  if (props.embedded) queryForm.warehouseId = props.warehouseId;
  loadData();
  if (props.embedded) return;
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
});
</script>

<template>
  <component :is="embedded ? 'div' : Page">
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template v-if="embedded" #tip>
        <span class="text-xs text-text-tertiary">
          当前仓库：{{ warehouseName || warehouseId }}
        </span>
      </template>
      <Form.Item label="库区编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-40"
          placeholder="请输入库区编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="库区名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="模糊匹配库区名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item v-if="!embedded" label="所属仓库" name="warehouseId">
        <Select
          v-model:value="queryForm.warehouseId"
          :options="warehouseOptions"
          allow-clear
          class="w-40"
          placeholder="请选择仓库"
          show-search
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
        <Button type="primary" @click="openCreate">新增库区</Button>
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
        :scroll="{ x: 1160 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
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
                @click="openDetail(record as WmsCoreZoneDTO)"
                >详情</Button
              >
              <Button
                size="small"
                type="link"
                @click="openEdit(record as WmsCoreZoneDTO)"
                >修改</Button
              >
              <Button
                size="small"
                type="link"
                @click="emit('viewLocations', record as WmsCoreZoneDTO)"
                >库位</Button
              >
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="库区详情"
      width="540px"
    >
      <WmsZoneDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增库区' : '修改库区'"
      width="520px"
    >
      <WmsZoneUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :warehouse-id="embedded ? warehouseId : undefined"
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
