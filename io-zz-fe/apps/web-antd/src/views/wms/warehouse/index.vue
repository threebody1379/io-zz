<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  WmsCoreWarehouseDTO,
  WmsCoreWarehouseQuery,
  WmsCoreWarehouseType,
  WmsCoreZoneDTO,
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
  Tabs,
  Tag,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreWarehousePageApi,
  getWmsCoreWarehouseTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';

import WmsLocationIndex from '../location/index.vue';
import WmsZoneIndex from '../zone/index.vue';
import WmsWarehouseDetail from './detail.vue';
import WmsWarehouseUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
  type?: WmsCoreWarehouseType;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
  type: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<WmsCoreWarehouseDTO[]>([]);
const total = ref(0);
const typeOptions = ref<{ code: string; name: string }[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof WmsWarehouseUpsert>>();

/** 库区管理抽屉：页签切换到库区/库位列表，均按当前仓库过滤 */
const zoneManageOpen = ref(false);
const zoneManageTab = ref('zone');
const zoneManageWarehouseId = ref<number>();
const zoneManageWarehouseName = ref('');
/** 从库区行进入库位页签时的库区过滤条件 */
const zoneManageZoneId = ref<number>();
const zoneManageZoneName = ref('');

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '仓库编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '仓库名称', minWidth: 170 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 110 },
  { dataIndex: 'address', key: 'address', title: '地址', minWidth: 200 },
  { dataIndex: 'contactName', key: 'contactName', title: '联系人', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { key: 'operation', title: '操作', fixed: 'right', width: 280 },
];

function optionText(code?: string) {
  return (
    typeOptions.value.find((item) => item.code === code)?.name ?? code ?? '-'
  );
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: WmsCoreWarehouseQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.code) params.code = queryForm.code.trim();
    if (queryForm.nameLike) params.nameLike = queryForm.nameLike.trim();
    if (queryForm.type) params.type = queryForm.type;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getWmsCoreWarehousePageApi(params);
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

function openDetail(row: WmsCoreWarehouseDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: WmsCoreWarehouseDTO) {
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

function openZoneManage(row: WmsCoreWarehouseDTO) {
  zoneManageWarehouseId.value = row.id;
  zoneManageWarehouseName.value = row.name || row.code || '';
  zoneManageZoneId.value = undefined;
  zoneManageZoneName.value = '';
  zoneManageTab.value = 'zone';
  zoneManageOpen.value = true;
}

/** 库区行「库位」入口：切到库位页签并按该库区过滤 */
function handleViewZoneLocations(zone: WmsCoreZoneDTO) {
  zoneManageZoneId.value = zone.id;
  zoneManageZoneName.value = zone.name || zone.code || '';
  zoneManageTab.value = 'location';
}

/** 手动切回库区页签时清除库区过滤，库位页签恢复全仓视角 */
function handleManageTabChange(key: string | number) {
  if (String(key) === 'zone') {
    zoneManageZoneId.value = undefined;
    zoneManageZoneName.value = '';
  }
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
  getWmsCoreWarehouseTypeOptions()
    .then((list) => {
      typeOptions.value = list;
    })
    .catch(() => {
      typeOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="仓库编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-40"
          placeholder="请输入仓库编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="仓库名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-44"
          placeholder="模糊匹配仓库名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="仓库类型" name="type">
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
        <Button type="primary" @click="openCreate">新增仓库</Button>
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
        :scroll="{ x: 1280 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">{{
            optionText(record.type)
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
                @click="openDetail(record as WmsCoreWarehouseDTO)"
                >详情</Button
              >
              <Button
                size="small"
                type="link"
                @click="openEdit(record as WmsCoreWarehouseDTO)"
                >修改</Button
              >
              <Button
                size="small"
                type="link"
                @click="openZoneManage(record as WmsCoreWarehouseDTO)"
                >库区管理</Button
              >
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="仓库详情"
      width="580px"
    >
      <WmsWarehouseDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增仓库' : '修改仓库'"
      width="560px"
    >
      <WmsWarehouseUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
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

    <Drawer
      v-model:open="zoneManageOpen"
      :footer="null"
      placement="right"
      title="库区管理"
      width="1120px"
    >
      <Tabs
        v-model:active-key="zoneManageTab"
        class="px-4 pt-1"
        @change="handleManageTabChange"
      >
        <Tabs.TabPane key="zone" tab="库区">
          <WmsZoneIndex
            v-if="zoneManageOpen && zoneManageTab === 'zone'"
            embedded
            :warehouse-id="zoneManageWarehouseId"
            :warehouse-name="zoneManageWarehouseName"
            @view-locations="handleViewZoneLocations"
          />
        </Tabs.TabPane>
        <Tabs.TabPane key="location" tab="库位">
          <WmsLocationIndex
            v-if="zoneManageOpen && zoneManageTab === 'location'"
            embedded
            :warehouse-id="zoneManageWarehouseId"
            :warehouse-name="zoneManageWarehouseName"
            :zone-id="zoneManageZoneId"
            :zone-name="zoneManageZoneName"
          />
        </Tabs.TabPane>
      </Tabs>
    </Drawer>
  </Page>
</template>
