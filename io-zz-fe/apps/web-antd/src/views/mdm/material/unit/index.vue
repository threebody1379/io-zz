<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  UnitDimension,
  UnitDTO,
  UnitPageQuery,
  WebOption,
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
  getUnitDimensionOptions,
  getUnitPageApi,
  getUnitStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import UnitDetail from './detail.vue';
import UnitUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  dimension?: UnitDimension;
  nameLike?: string;
  status?: EnableStatus;
}>({
  code: undefined,
  dimension: undefined,
  nameLike: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<UnitDTO[]>([]);
const total = ref(0);

/** 量纲 / 状态下拉选项 */
const dimensionOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof UnitUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '单位编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '单位名称', minWidth: 160 },
  { dataIndex: 'symbol', key: 'symbol', title: '符号', width: 100 },
  { dataIndex: 'dimension', key: 'dimension', title: '量纲', width: 110 },
  { dataIndex: 'decimalPlaces', key: 'decimalPlaces', title: '小数位', width: 90 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 130,
  },
];

/** 量纲 → 文本 */
function dimensionText(dimension?: UnitDimension) {
  return (
    dimensionOptions.value.find((item) => item.code === dimension)?.name ??
    dimension ??
    '-'
  );
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, dimension, nameLike, status } = queryForm;
    const params: UnitPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code?.trim()) params.code = code.trim();
    if (dimension) params.dimension = dimension;
    if (nameLike?.trim()) params.nameLike = nameLike.trim();
    if (status) params.status = status;
    const pageData = await getUnitPageApi(params);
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
  queryForm.dimension = undefined;
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: UnitDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: UnitDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getUnitDimensionOptions().then((options) => {
    dimensionOptions.value = options;
  });
  getUnitStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          计量单位为主数据字典，被物料或换算行引用时禁止禁用或修改量纲。
        </span>
      </template>
      <Form.Item label="单位编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入单位编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="单位名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-48"
          placeholder="请输入单位名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="量纲" name="dimension">
        <Select
          v-model:value="queryForm.dimension"
          allow-clear
          class="w-36"
          placeholder="请选择量纲"
          :options="
            dimensionOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-32"
          placeholder="请选择状态"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增单位</Button>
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
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'code'">
            {{ record.code || '-' }}
          </template>
          <template v-if="column.key === 'symbol'">
            {{ record.symbol || '-' }}
          </template>
          <template v-if="column.key === 'dimension'">
            {{ dimensionText(record.dimension) }}
          </template>
          <template v-if="column.key === 'decimalPlaces'">
            {{ record.decimalPlaces ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'creator'">
            {{ record.creator || '-' }}
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as UnitDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as UnitDTO)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="计量单位详情"
      width="620px"
    >
      <UnitDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增计量单位' : '修改计量单位'"
      width="520px"
    >
      <UnitUpsert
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
  </Page>
</template>
