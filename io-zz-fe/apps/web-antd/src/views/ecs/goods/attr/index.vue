<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  GoodsAttrDTO,
  GoodsAttrPageQuery,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getGoodsAttrPageApi,
  getGoodsAttrScopeOptions,
  getGoodsAttrStatusOptions,
  getGoodsAttrTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import GoodsAttrDetail from './detail.vue';
import GoodsAttrUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  name?: string;
  type?: string;
  status?: EnableStatus;
}>({
  code: undefined,
  name: undefined,
  type: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<GoodsAttrDTO[]>([]);
const total = ref(0);

/** 状态下拉选项 */
const statusOptions = ref<WebOption[]>([]);
/** 录入方式下拉选项 */
const typeOptions = ref<WebOption[]>([]);
/** 适用范围下拉选项 */
const scopeOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
/** 详情组件 key：每次点击详情递增，强制重新挂载以重新查询 detail 接口 */
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof GoodsAttrUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '属性编码', width: 160 },
  { dataIndex: 'name', key: 'name', title: '属性名称', minWidth: 140 },
  { dataIndex: 'type', key: 'type', title: '录入方式', width: 110 },
  { dataIndex: 'scopes', key: 'scopes', title: '适用范围', width: 150 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 录入方式 → 文本 */
function typeText(type?: string) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

/** 适用范围 → 文案列表 */
function scopeName(code: string) {
  return scopeOptions.value.find((item) => item.code === code)?.name ?? code;
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, name, type, status } = queryForm;
    const params: GoodsAttrPageQuery = { page: pager.current, pageSize: pager.pageSize };
    if (code) params.code = code;
    if (name) params.name = name;
    if (type) params.type = type as GoodsAttrPageQuery['type'];
    if (status) params.status = status;
    const pageData = await getGoodsAttrPageApi(params);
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
  queryForm.name = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情：每次点击都重新挂载详情组件，保证重新查询一次 detail */
function openDetail(row: GoodsAttrDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: GoodsAttrDTO) {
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
  getGoodsAttrStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getGoodsAttrTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getGoodsAttrScopeOptions().then((options) => {
    scopeOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="属性编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-48"
            placeholder="请输入属性编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="属性名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-48"
            placeholder="请输入属性名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="录入方式" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-36"
            placeholder="请选择录入方式"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增属性</Button>
      </div>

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
          <template v-if="column.key === 'type'">
            {{ typeText((record as GoodsAttrDTO).type) }}
          </template>
          <template v-if="column.key === 'scopes'">
            <template v-if="(record as GoodsAttrDTO).scopes?.length">
              <Tag v-for="s in (record as GoodsAttrDTO).scopes" :key="s" class="mr-1">
                {{ scopeName(s) }}
              </Tag>
            </template>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'priority'">
            {{ (record as GoodsAttrDTO).priority ?? 0 }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="(record as GoodsAttrDTO).status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText((record as GoodsAttrDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as GoodsAttrDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as GoodsAttrDTO)">详情</Button>
              <Button size="small" type="link" @click="openEdit(record as GoodsAttrDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="detailOpen" placement="right" title="属性详情" width="620px">
      <GoodsAttrDetail :key="detailKey" :id="detailId" />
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
      :title="upsertId === undefined ? '新增属性' : '修改属性'"
      width="560px"
    >
      <GoodsAttrUpsert v-if="upsertOpen" ref="upsertRef" :id="upsertId" @success="handleUpsertSuccess" />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
