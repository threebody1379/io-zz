<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  WmsCoreLocationDTO,
  WmsCoreLocationType,
  WmsCoreWarehouseDTO,
  WmsCoreWarehouseType,
  WmsCoreZoneDTO,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Spin, Table, Tabs, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getWmsCoreLocationPageApi,
  getWmsCoreLocationTypeOptions,
  getWmsCoreWarehouseDetailApi,
  getWmsCoreWarehouseTypeOptions,
  getWmsCoreZonePageApi,
} from '#/api';

/** 详情 ID */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsCoreWarehouseDTO>(null);
const typeOptions = ref<{ code: string; name: string }[]>([]);

/** 详情内页签：仓库信息 / 查看库区 / 查看库位置 */
const activeTab = ref('basic');

const zoneLoading = ref(false);
const zoneRecords = ref<WmsCoreZoneDTO[]>([]);
const zoneTotal = ref(0);
const zonePager = reactive({ current: 1, pageSize: 10 });

const locationLoading = ref(false);
const locationRecords = ref<WmsCoreLocationDTO[]>([]);
const locationTotal = ref(0);
const locationPager = reactive({ current: 1, pageSize: 10 });
const locationTypeOptions = ref<{ code: string; name: string }[]>([]);

const zoneColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '库区编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '库区名称', minWidth: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'remark', key: 'remark', title: '备注', minWidth: 160 },
];

const locationColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '库位编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '库位名称', minWidth: 150 },
  { dataIndex: 'zoneName', key: 'zoneName', title: '所属库区', width: 130 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
];

function optionText(options: { code: string; name: string }[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: WmsCoreWarehouseType) {
  return optionText(typeOptions.value, type);
}

function statusTagColor(status?: EnableStatus) {
  if (status === 'ENABLE') return 'success';
  if (status === 'DISABLE') return 'error';
  return 'default';
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
}

function locationTypeText(type?: WmsCoreLocationType) {
  return optionText(locationTypeOptions.value, type);
}

async function loadZones() {
  const warehouseId = props.id;
  if (warehouseId === undefined) return;
  zoneLoading.value = true;
  try {
    const pageData = await getWmsCoreZonePageApi({
      warehouseId,
      page: zonePager.current,
      pageSize: zonePager.pageSize,
    });
    zoneRecords.value = pageData.records ?? [];
    zoneTotal.value = pageData.total ?? 0;
  } finally {
    zoneLoading.value = false;
  }
}

async function loadLocations() {
  const warehouseId = props.id;
  if (warehouseId === undefined) return;
  locationLoading.value = true;
  try {
    const pageData = await getWmsCoreLocationPageApi({
      warehouseId,
      page: locationPager.current,
      pageSize: locationPager.pageSize,
    });
    locationRecords.value = pageData.records ?? [];
    locationTotal.value = pageData.total ?? 0;
  } finally {
    locationLoading.value = false;
  }
}

function handleTabChange(activeKey: string | number) {
  const key = String(activeKey);
  if (key === 'zone') loadZones();
  if (key === 'location') loadLocations();
}

function handleZoneTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  zonePager.current = pagination.current ?? 1;
  zonePager.pageSize = pagination.pageSize ?? 10;
  loadZones();
}

function handleLocationTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  locationPager.current = pagination.current ?? 1;
  locationPager.pageSize = pagination.pageSize ?? 10;
  loadLocations();
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    activeTab.value = 'basic';
    zoneRecords.value = [];
    locationRecords.value = [];
    zonePager.current = 1;
    locationPager.current = 1;
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getWmsCoreWarehouseDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsCoreWarehouseTypeOptions()
  .then((list) => {
    typeOptions.value = list;
  })
  .catch(() => {
    typeOptions.value = [];
  });

getWmsCoreLocationTypeOptions()
  .then((list) => {
    locationTypeOptions.value = list;
  })
  .catch(() => {
    locationTypeOptions.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <Tabs
      v-if="detailData"
      v-model:active-key="activeTab"
      @change="handleTabChange"
    >
      <Tabs.TabPane key="basic" tab="仓库信息">
        <!-- 仓库信息 -->
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">仓库信息</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">仓库编码</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.code || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">仓库名称</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.name || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">仓库类型</div>
              <div class="mt-1 text-sm">{{ typeText(detailData.type) }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">状态</div>
              <div class="mt-1">
                <Tag :color="statusTagColor(detailData.status)">{{
                  statusText(detailData.status)
                }}</Tag>
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">所在地区</div>
              <div class="mt-1 break-all text-sm">
                {{
                  [detailData.province, detailData.city, detailData.district]
                    .filter(Boolean)
                    .join(' / ') || '-'
                }}
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">详细地址</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.address || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">联系人</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.contactName || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">联系电话</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.contactPhone || '-' }}
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">备注</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.remark || '-' }}
              </div>
            </div>
          </div>
        </section>

        <div class="my-5 border-t border-dashed border-border"></div>

        <!-- 系统信息 -->
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">系统信息</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">创建人</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.creator || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">创建时间</div>
              <div class="mt-1 text-sm">
                {{ formatDateTime(detailData.createTime) }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">修改人</div>
              <div class="mt-1 break-all text-sm">
                {{ detailData.modifier || '-' }}
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">修改时间</div>
              <div class="mt-1 text-sm">
                {{ formatDateTime(detailData.modifyTime) }}
              </div>
            </div>
          </div>
        </section>
      </Tabs.TabPane>

      <Tabs.TabPane key="zone" tab="查看库区">
        <Table
          :columns="zoneColumns"
          :data-source="zoneRecords"
          :loading="zoneLoading"
          :pagination="{
            current: zonePager.current,
            pageSize: zonePager.pageSize,
            showSizeChanger: true,
            showTotal: (t: number) => `共 ${t} 条`,
            total: zoneTotal,
          }"
          :scroll="{ x: 560 }"
          row-key="id"
          @change="handleZoneTableChange"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'status'">
              <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(record.status) }}
              </Tag>
            </template>
          </template>
        </Table>
      </Tabs.TabPane>

      <Tabs.TabPane key="location" tab="查看库位置">
        <Table
          :columns="locationColumns"
          :data-source="locationRecords"
          :loading="locationLoading"
          :pagination="{
            current: locationPager.current,
            pageSize: locationPager.pageSize,
            showSizeChanger: true,
            showTotal: (t: number) => `共 ${t} 条`,
            total: locationTotal,
          }"
          :scroll="{ x: 620 }"
          row-key="id"
          @change="handleLocationTableChange"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'type'">{{
              locationTypeText(record.type)
            }}</template>
            <template v-if="column.key === 'status'">
              <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(record.status) }}
              </Tag>
            </template>
          </template>
        </Table>
      </Tabs.TabPane>
    </Tabs>
  </Spin>
</template>
